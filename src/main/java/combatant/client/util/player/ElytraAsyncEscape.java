/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.player;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.task.TaskScope;
import combatant.client.runtime.time.MonotonicClock;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.player.ElytraEscapePlanner.CollisionWorld;
import combatant.client.util.player.ElytraEscapePlanner.Trajectory;
import combatant.client.util.player.ElytraFlightPhysics.FlightModel;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldCollisionQueries;
import combatant.client.util.world.observation.WorldCollisionSnapshot;
import combatant.client.util.world.observation.WorldEnvironmentQueries;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Client-owned advisory flight search. Worker results are headings, never permission to move. */
public final class ElytraAsyncEscape {
    private static final long CAPTURE_NANOS = 1_500_000L;
    private static final long LIVE_SEARCH_NANOS = 1_500_000L;
    // Admission estimate for a single search's retained query data, not a spatial radius.
    private static final long SNAPSHOT_BYTES = 8L * 1024 * 1024;
    private static final long QUERY_BYTES = 256;
    private static final long BOX_BYTES = 128;
    private static final long LAYER_BYTES = 64;

    /** Shared by the block and crystal search during one safety callback. */
    public static final class Budget {
        private long liveRemaining = LIVE_SEARCH_NANOS;
        private long captureRemaining = CAPTURE_NANOS;

        private static long remaining(long budget, long start) {
            return Math.max(0, budget - MonotonicClock.elapsedNanos(start, MonotonicClock.nowNanos()));
        }
    }

    /** FlightModel.boost must be a captured, pure function; candidates must already be normalized. */
    public record Request(AABB bounds, Vec3 velocity, Rotation intended, int horizon,
                          FlightModel physics, Trajectory baseline, Vec3 avoidPoint,
                          boolean avoidFloor, boolean avoidLava, List<Rotation> candidates) {
        public Request {
            candidates = List.copyOf(candidates);
            if (horizon < 1 || (baseline == null) == (avoidPoint == null)) {
                throw new IllegalArgumentException("Expected a block or crystal escape request");
            }
        }

        Trajectory evaluate(CollisionWorld world, Rotation heading) {
            return baseline != null
                    ? ElytraEscapePlanner.evaluateEscapeCandidate(world, bounds, velocity, heading, horizon, physics, baseline)
                    : ElytraEscapePlanner.forecastSafe(world, bounds, velocity, heading, horizon, physics, avoidPoint);
        }

        int compare(Choice a, Choice b) {
            if (baseline != null) {
                return ElytraEscapePlanner.compareEscape(a.trajectory(), a.heading(), b.trajectory(), b.heading(), intended);
            }
            int nearest = Double.compare(b.trajectory().nearestDistanceSquared(), a.trajectory().nearestDistanceSquared());
            if (nearest != 0) return nearest;
            return Double.compare(b.trajectory().endPosition().distanceToSqr(avoidPoint),
                    a.trajectory().endPosition().distanceToSqr(avoidPoint));
        }
    }

    private record Choice(Rotation heading, Trajectory trajectory) { }

    private final TaskScope scope = new TaskScope(1);
    private List<Need> pending = List.of();
    private int pendingIndex;
    private LocalPlayer actor;
    private long epoch;
    private int startAge;
    private Worker worker;
    private TaskScope.Task task;
    private WorldCollisionQueries.GeometryCapture capture;
    private List<Rotation> hints = List.of();
    private long retainedBytes;
    private boolean exhausted;
    private int fallbackIndex;
    private int hintIndex;
    private boolean preferFallback;

    /** Re-evaluate the selected heading against the current actor, world and full requested horizon. */
    public Rotation select(LocalPlayer player, Request request, CollisionWorld live, Rotation committed, Budget budget) {
        var view = ClientWorldView.current();
        if (view == null) {
            reset();
            return null;
        }
        boolean sameActor = actor == player && epoch == view.worldEpoch();
        boolean samePolicy = worker != null && worker.request.avoidFloor() == request.avoidFloor()
                && worker.request.avoidLava() == request.avoidLava()
                && (worker.request.baseline() == null) == (request.baseline() == null)
                && Objects.equals(worker.request.avoidPoint(), request.avoidPoint());
        if (sameActor && samePolicy && player.tickCount >= startAge) collect();
        if (!sameActor || worker != null && (!samePolicy || player.tickCount - startAge >= worker.request.horizon()
                || player.tickCount < startAge)) {
            boolean retainHints = sameActor && samePolicy && player.tickCount >= startAge;
            int nextCandidate = fallbackIndex, nextHint = hintIndex;
            boolean nextFallback = preferFallback;
            List<Rotation> previousHints = retainHints ? hints : List.of();
            reset();
            if (retainHints) {
                fallbackIndex = nextCandidate;
                hintIndex = nextHint;
                preferFallback = nextFallback;
                hints = previousHints;
            }
        }
        if (worker == null) {
            actor = player;
            epoch = view.worldEpoch();
            startAge = player.tickCount;
            worker = new Worker(request, player.level().getMinY(), player.level().getMaxY());
        }
        long started = MonotonicClock.nowNanos();
        Choice result = validate(request, live, committed, started + budget.liveRemaining);
        budget.liveRemaining = Budget.remaining(budget.liveRemaining, started);
        // Do not spend the capture budget on a block escape already proven safe by the live solver.
        if (worker != null && budget.captureRemaining > 0
                && (result == null || request.baseline() == null || !result.trajectory().safe())) {
            started = MonotonicClock.nowNanos();
            advance(view, started + budget.captureRemaining);
            budget.captureRemaining = Budget.remaining(budget.captureRemaining, started);
        }
        return result == null ? null : result.heading();
    }

    private Choice validate(Request request, CollisionWorld live, Rotation committed, long deadline) {
        var checked = new HashSet<Rotation>();
        Choice best = null;
        if (committed != null) {
            Rotation heading = renormalize(committed);
            checked.add(heading);
            var outcome = request.evaluate(live, heading);
            if (outcome != null) {
                best = new Choice(heading, outcome);
                if (outcome.safe()) return best;
            }
        }
        if (!hints.isEmpty() && !preferFallback) {
            Rotation heading = renormalize(hints.get(Math.floorMod(hintIndex, hints.size())));
            if (checked.add(heading) && (committed == null || !expired(deadline))) {
                var outcome = evaluate(request, live, heading, deadline, committed == null);
                if (outcome != null) {
                    var choice = new Choice(heading, outcome);
                    if (best == null || request.compare(choice, best) < 0) best = choice;
                    if (outcome.safe() && request.baseline() != null) return best;
                }
                hintIndex++;
                preferFallback = true;
            } else if (checked.contains(heading) && committed != null) {
                hintIndex++;
            }
        }
        var candidates = request.candidates();
        boolean triedFallback = false;
        for (int i = 0; i < candidates.size(); i++) {
            // Guarantee one complete current forecast if no committed/proposed heading was evaluated.
            boolean first = checked.isEmpty();
            if (!first && expired(deadline)) break;
            Rotation heading = candidates.get(Math.floorMod(fallbackIndex++, candidates.size()));
            if (!checked.add(heading)) continue;
            triedFallback = true;
            try {
                var outcome = first ? request.evaluate(live, heading)
                        : request.evaluate(new DeadlineWorld(live, deadline), heading);
                if (outcome == null) continue;
                var choice = new Choice(heading, outcome);
                if (best == null || request.compare(choice, best) < 0) best = choice;
                if (request.baseline() != null && outcome.safe()
                        && ElytraEscapePlanner.deviation(heading, request.intended()) <= 12.0) break;
            } catch (BudgetExpired ignored) {
                // Discard the incomplete forecast; the next tick uses current physics.
                break;
            }
        }
        if (triedFallback) preferFallback = false;
        return best;
    }

    private static Trajectory evaluate(Request request, CollisionWorld live, Rotation heading,
                                       long deadline, boolean guaranteed) {
        try {
            return request.evaluate(guaranteed ? live : new DeadlineWorld(live, deadline), heading);
        } catch (BudgetExpired ignored) {
            return null;
        }
    }

    private static Rotation renormalize(Rotation heading) {
        return new Rotation(heading.yaw(), heading.pitch()).normalize();
    }

    private void collect() {
        if (task != null) {
            if (!task.isDone()) return;
            if (worker.failure != null) throw FailureBoundary.propagate(worker.failure);
            if (!task.tryCommit(() -> {
                if (!worker.hints.isEmpty() && !worker.hints.equals(hints)) {
                    hints = worker.hints;
                    hintIndex = 0;
                }
                pending = worker.needs;
                pendingIndex = 0;
            })) {
                reset();
                return;
            }
            task = null;
        }
    }

    private void advance(ClientWorldView view, long deadline) {
        if (task != null || exhausted || worker.finished()) return;
        if (!view.collisions().staticCaptureSupported()) {
            exhausted = true;
            closeCapture();
            pending = List.of();
            pendingIndex = 0;
            return;
        }
        WorldEnvironmentQueries.ColumnBatch columns = null;
        while (pendingIndex < pending.size() && !expired(deadline)) {
            if (capture == null && pendingIndex >= worker.readyAfter) break;
            Need need = pending.get(pendingIndex);
            if (retainedBytes + QUERY_BYTES > SNAPSHOT_BYTES) {
                exhausted = true;
                closeCapture();
                pending = List.of();
                pendingIndex = 0;
                return;
            }
            if (need instanceof GeometryNeed geometry) {
                if (capture == null) {
                    int capacity = (int) ((SNAPSHOT_BYTES - retainedBytes - QUERY_BYTES) / BOX_BYTES);
                    capture = view.collisions().beginStaticBlockGeometryCapture(geometry.volume(), Long.MAX_VALUE, capacity);
                }
                var result = capture.advanceUntil(Long.MAX_VALUE, deadline);
                if (result.status() == WorldCollisionSnapshot.CaptureStatus.IN_PROGRESS) break;
                WorldCollisionSnapshot snapshot = result.snapshot();
                if (snapshot != null && !view.collisions().staticGeometryCurrent(snapshot)) snapshot = null;
                closeCapture();
                if (snapshot != null) {
                    long bytes = QUERY_BYTES + BOX_BYTES * snapshot.boxCount()
                            + QUERY_BYTES * snapshot.bucketCount()
                            + QUERY_BYTES * snapshot.dependencies().sections().size();
                    if (bytes > SNAPSHOT_BYTES - retainedBytes) snapshot = null;
                    else retainedBytes += bytes - QUERY_BYTES;
                }
                worker.geometry.put(geometry, snapshot);
            } else if (need instanceof DryNeed dry) {
                worker.dry.put(dry, view.blocks().isDrySection(dry.x(), dry.y(), dry.z()));
            } else if (need instanceof ColumnNeed column) {
                if (columns == null) columns = view.environment().columnBatch();
                var facts = columns.fluidColumn(column.x(), column.y(), column.z(), column.above(), column.below());
                if (!facts.complete() || facts.dependencies() != null && !view.blocks().dependenciesCurrent(facts.dependencies())) {
                    facts = null;
                }
                if (facts != null) {
                    long bytes = LAYER_BYTES * facts.layers().size()
                            + (facts.dependencies() == null ? 0 : QUERY_BYTES * facts.dependencies().sections().size());
                    if (bytes > SNAPSHOT_BYTES - retainedBytes - QUERY_BYTES) facts = null;
                    else retainedBytes += bytes;
                }
                worker.columns.put(column, facts);
            }
            retainedBytes += QUERY_BYTES;
            pendingIndex++;
        }
        // A partly built capture belongs to the head of pending; do not let a worker replace that queue.
        if (capture != null || pendingIndex < worker.readyAfter || !worker.runnable()) return;
        try {
            task = scope.submit(Util.backgroundExecutor().service(), worker::run);
        } catch (RejectedExecutionException ignored) {
            // A cancelled older task may still occupy this scope; retry on the next owner tick.
        }
    }

    public void reset() {
        if (worker != null || task != null) scope.invalidate();
        closeCapture();
        pending = List.of();
        pendingIndex = 0;
        worker = null;
        task = null;
        actor = null;
        hints = List.of();
        retainedBytes = 0;
        exhausted = false;
        fallbackIndex = 0;
        hintIndex = 0;
        preferFallback = false;
    }

    private void closeCapture() {
        if (capture != null) {
            capture.close();
            capture = null;
        }
    }

    private static boolean expired(long deadline) {
        return MonotonicClock.reached(MonotonicClock.nowNanos(), deadline);
    }

    private static final class BudgetExpired extends RuntimeException {
        BudgetExpired() { super(null, null, false, false); }
    }

    private record DeadlineWorld(CollisionWorld live, long deadline) implements CollisionWorld {
        private void check() { if (expired(deadline)) throw new BudgetExpired(); }
        @Override public Vec3 move(AABB bounds, Vec3 movement) {
            check();
            return live.move(bounds, movement);
        }
        @Override public ElytraEscapePlanner.FluidRisk fluidRisk(AABB bounds, Vec3 movement) {
            check();
            return live.fluidRisk(bounds, movement);
        }
    }

    private sealed interface Need permits GeometryNeed, ColumnNeed, DryNeed { }

    /** Brick-aligned query volumes enable the existing section geometry cache to share payloads. */
    private record GeometryNeed(int x0, int y0, int z0, int x1, int y1, int z1) implements Need {
        static GeometryNeed of(AABB bounds) {
            if (!valid(bounds.minX) || !valid(bounds.minY) || !valid(bounds.minZ)
                    || !valid(bounds.maxX) || !valid(bounds.maxY) || !valid(bounds.maxZ)) return null;
            int x = Mth.floor(bounds.minX) & ~3, y = Mth.floor(bounds.minY) & ~3, z = Mth.floor(bounds.minZ) & ~3;
            return new GeometryNeed(x, y, z, Math.max(x + 4, (Mth.ceil(bounds.maxX) + 3) & ~3),
                    Math.max(y + 4, (Mth.ceil(bounds.maxY) + 3) & ~3), Math.max(z + 4, (Mth.ceil(bounds.maxZ) + 3) & ~3));
        }
        private static boolean valid(double value) {
            return Double.isFinite(value) && Math.abs(value) <= Level.MAX_LEVEL_SIZE;
        }
        AABB volume() { return new AABB(x0, y0, z0, x1, y1, z1); }
    }

    private record DryNeed(int x, int y, int z) implements Need { }
    private record ColumnNeed(int x, int y, int z, int above, int below) implements Need { }

    private static final class Candidate {
        final Rotation heading;
        Set<Need> waiting = Set.of();
        boolean done;
        Candidate(Rotation heading) { this.heading = heading; }
    }

    /** Map ownership alternates between the client and the running task; no live provider is retained. */
    private static final class Worker {
        private final Request request;
        private final int minY, maxY;
        private final List<Candidate> candidates;
        private final Map<GeometryNeed, WorldCollisionSnapshot> geometry = new HashMap<>();
        private final Map<ColumnNeed, WorldEnvironmentQueries.FluidColumn> columns = new HashMap<>();
        private final Map<DryNeed, Boolean> dry = new HashMap<>();
        private final List<Choice> choices = new ArrayList<>();
        private List<Rotation> hints = List.of();
        private List<Need> needs = List.of();
        private int readyAfter;
        private volatile Throwable failure;

        Worker(Request request, int minY, int maxY) {
            this.request = request;
            this.minY = minY;
            this.maxY = maxY;
            this.candidates = request.candidates().stream().map(Candidate::new).toList();
        }

        boolean finished() { return candidates.stream().allMatch(c -> c.done); }
        boolean runnable() { return candidates.stream().anyMatch(c -> !c.done && c.waiting.stream().allMatch(this::resolved)); }
        boolean resolved(Need need) {
            if (need instanceof GeometryNeed g) return geometry.containsKey(g);
            if (need instanceof DryNeed d) return dry.containsKey(d);
            return columns.containsKey((ColumnNeed) need);
        }

        void run(TaskScope.Task task) {
            try {
                var requested = new LinkedHashSet<Need>();
                long waitingBytes = 0;
                int nextReadyAfter = 0;
                var world = new DetachedWorld(this, task);
                for (Candidate candidate : candidates) {
                    task.checkCancelled();
                    if (candidate.done) continue;
                    if (candidate.waiting.stream().allMatch(this::resolved)) {
                        world.begin();
                        Trajectory result = request.evaluate(world, candidate.heading);
                        if (world.unavailable || world.missing.isEmpty()) {
                            candidate.done = true;
                            candidate.waiting = Set.of();
                            if (!world.unavailable && result != null) choices.add(new Choice(candidate.heading, result));
                        } else {
                            candidate.waiting = new LinkedHashSet<>(world.missing);
                        }
                    }
                    long bytes = QUERY_BYTES * candidate.waiting.size();
                    if (bytes > SNAPSHOT_BYTES - waitingBytes) {
                        candidate.done = true;
                        candidate.waiting = Set.of();
                        continue;
                    }
                    waitingBytes += bytes;
                    for (Need need : candidate.waiting) {
                        if (!resolved(need)) requested.add(need);
                    }
                    if (nextReadyAfter == 0 && !requested.isEmpty()) nextReadyAfter = requested.size();
                }
                // Risk comparison has a damage epsilon and is not guaranteed transitive; insertion ranking avoids TimSort.
                var ordered = new ArrayList<Choice>();
                for (Choice choice : choices) {
                    int i = 0;
                    while (i < ordered.size() && request.compare(choice, ordered.get(i)) >= 0) i++;
                    ordered.add(i, choice);
                }
                hints = ordered.stream().map(Choice::heading).toList();
                needs = List.copyOf(requested);
                readyAfter = nextReadyAfter;
            } catch (java.util.concurrent.CancellationException cancelled) {
                throw cancelled;
            } catch (RuntimeException | Error cause) {
                failure = cause;
                throw cause;
            }
        }
    }

    private static final class DetachedWorld implements CollisionWorld {
        private static final WorldEnvironmentQueries.FluidColumn DISCOVERY_COLUMN = new WorldEnvironmentQueries.FluidColumn(
                WorldEnvironmentQueries.ColumnStatus.COMPLETE, List.of(), null);
        private static final WorldEnvironmentQueries.FluidColumn UNKNOWN_COLUMN = new WorldEnvironmentQueries.FluidColumn(
                WorldEnvironmentQueries.ColumnStatus.UNAVAILABLE, List.of(), null);
        private final Worker worker;
        private final TaskScope.Task task;
        private final LinkedHashSet<Need> missing = new LinkedHashSet<>();
        private boolean unavailable;

        DetachedWorld(Worker worker, TaskScope.Task task) { this.worker = worker; this.task = task; }
        void begin() { missing.clear(); unavailable = false; }

        @Override public Vec3 move(AABB bounds, Vec3 movement) {
            task.checkCancelled();
            GeometryNeed key = GeometryNeed.of(bounds.expandTowards(movement));
            if (key == null) { unavailable = true; return null; }
            var snapshot = worker.geometry.get(key);
            if (snapshot == null) {
                if (worker.geometry.containsKey(key)) { unavailable = true; return null; }
                missing.add(key);
                // Trace the speculative free-flight corridor to request all needed regions in one pass.
                // A candidate with any missing key is never published, even if this rollout looks safe.
                return movement;
            }
            var result = snapshot.clipBoxMovement(bounds, movement);
            if (result.status() == WorldCollisionQueries.Status.UNKNOWN) unavailable = true;
            return result.displacement();
        }

        @Override public ElytraEscapePlanner.FluidRisk fluidRisk(AABB bounds, Vec3 movement) {
            task.checkCancelled();
            return ElytraEscapePlanner.evaluateFluidRisk(bounds, movement, worker.request.avoidFloor(),
                    worker.request.avoidLava(), this::column);
        }

        private WorldEnvironmentQueries.FluidColumn column(int x, int y, int z, int above, int below) {
            var key = new ColumnNeed(x, y, z, above, below);
            var column = worker.columns.get(key);
            if (column != null) return column;
            if (worker.columns.containsKey(key)) { unavailable = true; return UNKNOWN_COLUMN; }
            // Dry sections prove that no fluid layers exist, independent of solid support.
            // Capture exact columns only in wet or unavailable sections.
            int low = Math.max(worker.minY, y - below), high = Math.min(worker.maxY - 1, y + above);
            if (low > high) return DISCOVERY_COLUMN;
            for (int sy = low >> 4; sy <= high >> 4; sy++) {
                if (Boolean.FALSE.equals(worker.dry.get(new DryNeed(x >> 4, sy, z >> 4)))) {
                    missing.add(key);
                    return DISCOVERY_COLUMN;
                }
            }
            for (int sy = low >> 4; sy <= high >> 4; sy++) {
                var dry = new DryNeed(x >> 4, sy, z >> 4);
                if (!worker.dry.containsKey(dry)) missing.add(dry);
            }
            return DISCOVERY_COLUMN;
        }
    }
}
