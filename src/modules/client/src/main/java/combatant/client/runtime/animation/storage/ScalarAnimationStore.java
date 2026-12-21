/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.AnimationClock;
import combatant.client.runtime.animation.clock.ClockSnapshot;
import combatant.client.runtime.animation.driver.SpringDriver;
import combatant.client.runtime.animation.driver.ExponentialDriver;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarSpring;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import combatant.client.runtime.animation.track.ScalarExponential;
import combatant.client.runtime.animation.track.ScalarTween;
import combatant.client.runtime.animation.track.ScalarTimedTrack;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;

import java.util.Arrays;
import java.util.Objects;

/**
 * Owner-affine scalar animation storage. Live handles retain their last output after completion;
 * releasing a handle revokes it immediately. Only active tracks and due dormant tracks
 * are visited by advance; definitions are immutable and may be shared across tracks.
 */
public final class ScalarAnimationStore implements AutoCloseable {
    public static final int MAX_CAPACITY = 1 << 20;

    public enum Status { SCHEDULED, FINISHED, FAILED }
    public enum TimelineFailure { MARKER_CAPACITY, OUTPUT }

    /** A cold-path capability containing a primitive slot/generation token and scope identity. */
    public static final class Handle {
        private final Object scope;
        private final long token;

        private Handle(Object scope, long token) {
            this.scope = scope;
            this.token = token;
        }

        public long token() { return token; }
    }

    private static final byte FREE = 0, SCHEDULED = 1, FINISHED = 2, FAILED = 3;
    private final OwnerScope owner;
    private final AnimationMemoryBudget.Reservation reservation;
    private final long[] activationBytes;
    private final AnimationClock clock;
    private final Thread thread = Thread.currentThread();
    private final Object scope = new Object();
    private final int[] generation, nextFree, denseIndex, heapIndex;
    private final long[] activationRevision;
    private final byte[] status;
    private static final byte TIMED_KIND = 0, SPRING_KIND = 1, EXPONENTIAL_KIND = 2, TIMELINE_KIND = 3;
    private final byte[] kind;
    private SpringBucket springs;
    private ExponentialBucket exponentials;
    private TimelineBucket timelines;
    private SlotQueue markerReady;
    private final float[] values;
    private final boolean[] contributes;
    private final int[] denseSlot;
    private final long[] origins;
    private final ScalarTimedTrack[] definitions;
    private int[] keyframeCursors;
    private final int[] heapSlot;
    private final long[] heapDeadline, heapOrigin;
    private final ScalarTimedTrack[] heapDefinition;
    private final SlotQueue dirty, terminal;
    private ClockSnapshot boundary;
    private int freeHead, active, dormant, live;
    private int dormantTimelines, peakLive, lastVisited;
    private long admissions, replacements, releases, finished, failed, markerCapacityFailures;
    private long capacityRejections, budgetRejections, acceptedBoundaries, totalVisited, totalAwakened;
    private boolean closed;

    private ScalarAnimationStore(OwnerScope owner, AnimationClock clock, int capacity,
                                 AnimationMemoryBudget.Reservation reservation) {
        this.reservation = reservation;
        activationBytes = new long[capacity];
        this.owner = owner;
        this.clock = Objects.requireNonNull(clock);
        if (capacity < 1 || capacity > MAX_CAPACITY) throw new IllegalArgumentException("Invalid scalar animation capacity");
        boundary = Objects.requireNonNull(clock.snapshot());
        generation = new int[capacity];
        activationRevision = new long[capacity];
        nextFree = new int[capacity];
        denseIndex = new int[capacity];
        heapIndex = new int[capacity];
        status = new byte[capacity];
        kind = new byte[capacity];
        values = new float[capacity];
        contributes = new boolean[capacity];
        denseSlot = new int[capacity];
        origins = new long[capacity];
        definitions = new ScalarTimedTrack[capacity];
        heapSlot = new int[capacity];
        heapDeadline = new long[capacity];
        heapOrigin = new long[capacity];
        heapDefinition = new ScalarTimedTrack[capacity];
        dirty = new SlotQueue(capacity);
        terminal = new SlotQueue(capacity);
        Arrays.fill(generation, 1);
        Arrays.fill(denseIndex, -1);
        Arrays.fill(heapIndex, -1);
        for (int i = 0; i < capacity; i++) nextFree[i] = i + 1;
        nextFree[capacity - 1] = -1;
    }

    /** Allocates bounded storage and registers its disposal with the existing owner. */
    public static ScalarAnimationStore open(OwnerScope owner, AnimationClock clock, int capacity) {
        return open(owner, clock, capacity, AnimationMemoryBudget.shared());
    }

    /** Allows an isolated budget for hosts and deterministic admission tests. */
    public static ScalarAnimationStore open(OwnerScope owner, AnimationClock clock, int capacity,
                                            AnimationMemoryBudget budget) {
        var store = allocate(owner, clock, capacity, budget);
        try {
            return owner.own(store);
        } catch (RuntimeException | Error failure) {
            store.close();
            throw failure;
        }
    }

    /** Registry-owned allocation: the registry, not OwnerScope, retains this store. */
    static ScalarAnimationStore allocate(OwnerScope owner, AnimationClock clock, int capacity,
                                         AnimationMemoryBudget budget) {
        owner.requireOpen();
        Objects.requireNonNull(clock);
        if (capacity < 1 || capacity > MAX_CAPACITY) throw new IllegalArgumentException("Invalid scalar animation capacity");
        var reservation = Objects.requireNonNull(budget).reserve(AnimationMemoryBudget.storeBytes(capacity));
        try {
            return new ScalarAnimationStore(owner, clock, capacity, reservation);
        } catch (RuntimeException | Error failure) {
            reservation.close();
            throw failure;
        }
    }

    boolean isClosed() { return closed; }

    public int capacity() { return generation.length; }
    public int liveCount() { requireOpen(); return live; }
    public int scheduledCount() { requireOpen(); return active + dormant + springActiveCount() + exponentialActiveCount() + timelineActiveCount(); }
    public int activeCount() { requireOpen(); return active + springActiveCount() + exponentialActiveCount() + timelineActiveCount(); }
    private int springActiveCount() { return springs == null ? 0 : springs.size; }
    private int exponentialActiveCount() { return exponentials == null ? 0 : exponentials.size; }
    private int timelineActiveCount() { return timelines == null ? 0 : timelines.size; }
    public int dormantCount() { requireOpen(); return dormant; }

    /** Owner-thread, caller-owned diagnostic snapshot; no traversal or clock observation. */
    public static final class Statistics {
        private int capacity;
        private int live;
        private int peakLive;
        private int activeTimed;
        private int activeSpring;
        private int activeExponential;
        private int activeTimeline;
        private int dormantTimed;
        private int dormantTimeline;
        private int pendingDirty;
        private int pendingTerminal;
        private int pendingMarkerGroups;
        private int lastVisited;
        private long boundaryNanos;
        private long clockEpoch;
        private long reservedBytes;
        private long peakReservedBytes;
        private long admissions;
        private long replacements;
        private long releases;
        private long finished;
        private long failed;
        private long markerCapacityFailures;
        private long capacityRejections;
        private long budgetRejections;
        private long acceptedBoundaries;
        private long visited;
        private long awakened;

        public int capacity() { return capacity; }
        public int live() { return live; }
        public int peakLive() { return peakLive; }
        public int activeTimed() { return activeTimed; }
        public int activeSpring() { return activeSpring; }
        public int activeExponential() { return activeExponential; }
        public int activeTimeline() { return activeTimeline; }
        public int dormantTimed() { return dormantTimed; }
        public int dormantTimeline() { return dormantTimeline; }
        public int pendingDirty() { return pendingDirty; }
        public int pendingTerminal() { return pendingTerminal; }
        public int pendingMarkerGroups() { return pendingMarkerGroups; }
        public int lastVisited() { return lastVisited; }
        public long boundaryNanos() { return boundaryNanos; }
        public long clockEpoch() { return clockEpoch; }
        public long reservedBytes() { return reservedBytes; }
        public long peakReservedBytes() { return peakReservedBytes; }
        public long admissions() { return admissions; }
        public long replacements() { return replacements; }
        public long releases() { return releases; }
        public long finished() { return finished; }
        public long failed() { return failed; }
        public long markerCapacityFailures() { return markerCapacityFailures; }
        public long capacityRejections() { return capacityRejections; }
        public long budgetRejections() { return budgetRejections; }
        public long acceptedBoundaries() { return acceptedBoundaries; }
        public long visited() { return visited; }
        public long awakened() { return awakened; }
    }

    /** Counts are lifetime totals, except current gauges and lastVisited (last advance call). */
    public void copyStatistics(Statistics destination) {
        requireOpen();
        destination.capacity = capacity();
        destination.live = live;
        destination.peakLive = peakLive;
        destination.activeTimed = active;
        destination.activeSpring = springActiveCount();
        destination.activeExponential = exponentialActiveCount();
        destination.activeTimeline = timelineActiveCount();
        destination.dormantTimed = dormant - dormantTimelines;
        destination.dormantTimeline = dormantTimelines;
        destination.pendingDirty = dirty.size;
        destination.pendingTerminal = terminal.size;
        destination.pendingMarkerGroups = markerReady == null ? 0 : markerReady.size;
        destination.lastVisited = lastVisited;
        destination.boundaryNanos = boundary.timeNanos();
        destination.clockEpoch = boundary.epoch();
        destination.reservedBytes = reservation.bytes();
        destination.peakReservedBytes = reservation.peakBytes();
        destination.admissions = admissions;
        destination.replacements = replacements;
        destination.releases = releases;
        destination.finished = finished;
        destination.failed = failed;
        destination.markerCapacityFailures = markerCapacityFailures;
        destination.capacityRejections = capacityRejections;
        destination.budgetRejections = budgetRejections;
        destination.acceptedBoundaries = acceptedBoundaries;
        destination.visited = totalVisited;
        destination.awakened = totalAwakened;
    }

    private void requireFreeSlot() {
        if (freeHead < 0) {
            capacityRejections++;
            throw new IllegalStateException("Scalar animation capacity exhausted");
        }
    }

    private void reserveActivation(long bytes) {
        try {
            reservation.grow(bytes);
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            budgetRejections++;
            throw exhausted;
        }
    }

    private void enqueueTerminal(int slot) {
        if (status[slot] == FINISHED) finished++;
        else if (status[slot] == FAILED) {
            failed++;
            if (kind[slot] == TIMELINE_KIND
                    && timelines.playback[slot].failure == TimelineFailure.MARKER_CAPACITY) markerCapacityFailures++;
        }
        terminal.add(slot);
    }

    /**
     * Consumes the oldest pending output change, or zero when empty. Changes coalesce
     * per live slot until polled; the consumer reads the latest value/contribution.
     * Admission publishes once; subsequent changes compare scalar contribution/value
     * or the entire local timeline output vector (signed zero is distinct). Release revokes pending
     * publication; the releasing caller must detach its target. Tokens are local
     * to this store and are not capabilities for mutation.
     */
    public long pollDirtyToken() { requireOpen(); return poll(dirty); }

    /**
     * Consumes one FINISHED or FAILED edge, or zero when empty. Within an update,
     * timed, spring, exponential and timeline dense order precede due tracks ordered by deadline then slot. Release
     * and restart revoke undelivered edges; no callbacks run inside advance.
     * A consumer deferring an already polled edge must capture the handle and its
     * activation revision before another mutation, and validate both before delivery.
     */
    public long pollTerminalToken() { requireOpen(); return poll(terminal); }

    private long poll(SlotQueue queue) {
        int slot = queue.poll();
        return slot < 0 ? 0L : token(slot);
    }

    private long token(int slot) {
        return ((long) generation[slot] << 32) | Integer.toUnsignedLong(slot);
    }

    /** Dispatches an immutable scalar definition into its specialized retained bucket. */
    public Handle startPlayback(ScalarPlayback playback) {
        return switch (Objects.requireNonNull(playback)) {
            case ScalarPlayback.Timed timed -> start(timed.definition());
            case ScalarPlayback.Spring spring -> startSpring(spring.definition(),
                    spring.positionTolerance(), spring.velocityTolerance());
            case ScalarPlayback.Exponential exponential -> startExponential(exponential.definition(),
                    exponential.positionTolerance(), exponential.velocityTolerance());
        };
    }

    /** Explicitly replaces initial conditions on the same handle, not a velocity-preserving retarget. */
    public long restartPlayback(Handle handle, ScalarPlayback playback) {
        return switch (Objects.requireNonNull(playback)) {
            case ScalarPlayback.Timed timed -> restart(handle, timed.definition());
            case ScalarPlayback.Spring spring -> restartSpring(handle, spring.definition(),
                    spring.positionTolerance(), spring.velocityTolerance());
            case ScalarPlayback.Exponential exponential -> restartExponential(handle, exponential.definition(),
                    exponential.positionTolerance(), exponential.velocityTolerance());
        };
    }

    /** Retargets an admitted physical driver and returns the new directed endpoint or asymptote.
     * Invalid instructions leave the activation intact. Switching exponential modes is permitted;
     * switching between spring and exponential requires explicit restartPlayback.
     */
    public float retargetPlayback(Handle handle, ScalarRetarget instruction) {
        return switch (Objects.requireNonNull(instruction)) {
            case ScalarRetarget.Spring spring -> {
                retargetSpring(handle, spring.driver(), spring.target(),
                        spring.positionTolerance(), spring.velocityTolerance());
                yield finiteFloat(spring.target());
            }
            case ScalarRetarget.Smoothing smoothing -> {
                retargetSmoothing(handle, smoothing.driver(), smoothing.target(),
                        smoothing.positionTolerance(), smoothing.velocityTolerance());
                yield finiteFloat(smoothing.target());
            }
            case ScalarRetarget.Decay decay -> {
                ScalarExponential definition = decayReplacement(handle, decay.driver());
                float endpoint = finiteFloat(definition.target());
                restartExponential(handle, definition, decay.positionTolerance(), decay.velocityTolerance());
                yield endpoint;
            }
        };
    }

    /**
     * Starts at the most recently accepted update boundary, not at a fresh clock read.
     * A full bucket rejects admission without changing existing tracks.
     */
    public Handle start(ScalarTimedTrack definition) {
        requireOpen();
        requireActive();
        Objects.requireNonNull(definition);
        requireFreeSlot();
        boolean finished = definition.timing().finished(0L);
        float value = finished ? definition.terminalValue() : definition.sample(0L);
        long bytes = AnimationMemoryBudget.timedBytes(definition);
        reserveActivation(bytes);
        Handle handle;
        try {
            ensureTimedStorage(definition);
            handle = admit();
        } catch (RuntimeException | Error failure) {
            reservation.shrink(bytes);
            throw failure;
        }
        int slot = (int) handle.token;
        activationBytes[slot] = bytes;
        kind[slot] = TIMED_KIND;
        values[slot] = value;
        contributes[slot] = finished ? definition.timing().fill().after() : !Float.isNaN(value);
        status[slot] = finished ? FINISHED : SCHEDULED;
        dirty.add(slot);
        if (finished) enqueueTerminal(slot);
        else if (definition.timing().delayNanos() != 0L) {
            addDormant(slot, boundary.timeNanos(), definition);
        } else addActive(slot, boundary.timeNanos(), definition);
        return handle;
    }

    /** Starts a multi-output timeline at the accepted boundary. Base values are detached
     * for this activation; additive blending never uses a previous animated sample as base.
     * Marker capacity bounds all undelivered occurrences for this handle.
     */
    public Handle startTimeline(ScalarTimeline definition, TimelineOutputBindings bindings,
                                float[] base, int markerCapacity) {
        requireOpen();
        requireActive();
        requireFreeSlot();
        long bytes = AnimationMemoryBudget.timelineBytes(definition, bindings, markerCapacity);
        reserveActivation(bytes);
        TimelinePlayback playback;
        Handle handle;
        try {
            playback = new TimelinePlayback(definition, bindings, base, markerCapacity);
            ensureTimelines();
            handle = admit();
        } catch (RuntimeException | Error failure) {
            reservation.shrink(bytes);
            throw failure;
        }
        activationBytes[(int) handle.token] = bytes;
        installTimeline((int) handle.token, playback);
        return handle;
    }

    /** Replaces a live activation, revoking its previous outputs and pending markers.
     * Invalid admission leaves the previous activation intact. Target routing is local
     * to the new definition and must be rebound by the consumer after restart.
     */
    public long restartTimeline(Handle handle, ScalarTimeline definition, TimelineOutputBindings bindings,
                                float[] base, int markerCapacity) {
        int slot = requireSlot(handle);
        requireActive();
        long revision = Math.incrementExact(activationRevision[slot]);
        long bytes = AnimationMemoryBudget.timelineBytes(definition, bindings, markerCapacity);
        reserveActivation(bytes);
        TimelinePlayback playback;
        try {
            playback = new TimelinePlayback(definition, bindings, base, markerCapacity);
            ensureTimelines();
        } catch (RuntimeException | Error failure) {
            reservation.shrink(bytes);
            throw failure;
        }
        detachSchedule(slot);
        activationBytes[slot] = bytes;
        terminal.remove(slot);
        activationRevision[slot] = revision;
        replacements++;
        installTimeline(slot, playback);
        return revision;
    }

    private void ensureTimelines() {
        if (timelines == null) {
            var bucket = new TimelineBucket(capacity());
            var queue = new SlotQueue(capacity());
            timelines = bucket;
            markerReady = queue;
        }
    }

    private void installTimeline(int slot, TimelinePlayback playback) {
        kind[slot] = TIMELINE_KIND;
        values[slot] = Float.NaN;
        contributes[slot] = false;
        timelines.playback[slot] = playback;
        dirty.add(slot);
        if (playback.pending.size() != 0) markerReady.add(slot);
        PlaybackTiming timing = playback.timeline.timing();
        if (timing.finished(0L)) {
            status[slot] = FINISHED;
            enqueueTerminal(slot);
        } else {
            status[slot] = SCHEDULED;
            if (timing.delayNanos() != 0L) addDormant(slot, boundary.timeNanos(), null);
            else timelines.add(slot, boundary.timeNanos());
        }
    }

    public int timelineTargetCount(Handle handle) { return timeline(handle).output.length; }

    /** Copies the latest local target contributions; NaN means no contribution.
     * The owner thread must validate the activation revision before using previously
     * captured target routing. A restart can change the number and meaning of targets.
     */
    public void copyTimelineOutputs(Handle handle, float[] output, int offset) {
        float[] source = timeline(handle).output;
        Objects.checkFromIndexSize(offset, source.length, output.length);
        System.arraycopy(source, 0, output, offset, source.length);
    }

    /** Returns the reason for a failed timeline activation, otherwise null. */
    public TimelineFailure timelineFailure(Handle handle) { return timeline(handle).failure; }

    /** Oldest handle with undelivered marker occurrences, or zero. The token remains
     * queued until that activation's complete batch is drained or revoked.
     */
    public long peekTimelineMarkerToken() {
        requireOpen();
        return markerReady == null || markerReady.head < 0 ? 0L : token(markerReady.head);
    }

    /** Number of undelivered occurrences for the captured activation. */
    public int pendingTimelineMarkerCount(Handle handle, long revision) {
        int slot = requireSlot(handle);
        TimelinePlayback playback = timeline(handle);
        if (activationRevision[slot] != revision) throw new IllegalArgumentException("Stale timeline activation");
        return playback.pending.size();
    }

    /** Drains the full pending batch, preserving it on insufficient destination capacity.
     * Occurrences are ordered within one activation; the queue orders ready handles, not
     * individual markers across different timelines. A failed activation retains earlier
     * admitted occurrences. Release and restart revoke them.
     */
    public int drainTimelineMarkers(Handle handle, long revision, TimelineMarkerBuffer output) {
        int slot = requireSlot(handle);
        TimelinePlayback playback = timeline(handle);
        if (activationRevision[slot] != revision) throw new IllegalArgumentException("Stale timeline activation");
        int count = playback.pending.drainTo(output);
        markerReady.remove(slot);
        return count;
    }

    private TimelinePlayback timeline(Handle handle) {
        int slot = requireSlot(handle);
        if (kind[slot] != TIMELINE_KIND) throw new IllegalStateException("Not a timeline handle");
        return timelines.playback[slot];
    }

    private void ensureTimedStorage(ScalarTimedTrack definition) {
        if (definition instanceof ScalarKeyframe && keyframeCursors == null) {
            keyframeCursors = new int[capacity()];
        }
    }

    private Handle admit() {
        requireFreeSlot();
        int slot = freeHead;
        Handle handle = new Handle(scope, token(slot));
        freeHead = nextFree[slot];
        live++;
        admissions++;
        peakLive = Math.max(peakLive, live);
        activationRevision[slot] = 1L;
        return handle;
    }

    /** Starts an undelayed spring with position and velocity tolerances in value units and value units/s. */
    public Handle startSpring(ScalarSpring definition, double positionTolerance, double velocityTolerance) {
        requireOpen();
        requireActive();
        requireFreeSlot();
        boolean finished = validateSpring(definition, positionTolerance, velocityTolerance);
        ensureSprings();
        Handle handle = admit();
        int slot = (int) handle.token;
        installSpring(slot, definition, positionTolerance, velocityTolerance, finished);
        dirty.add(slot);
        return handle;
    }

    /** Replaces any live track with explicit spring initial conditions at the accepted boundary. */
    public long restartSpring(Handle handle, ScalarSpring definition,
                              double positionTolerance, double velocityTolerance) {
        int slot = requireSlot(handle);
        requireActive();
        boolean finished = validateSpring(definition, positionTolerance, velocityTolerance);
        long revision = Math.incrementExact(activationRevision[slot]);
        ensureSprings();
        detachSchedule(slot);
        terminal.remove(slot);
        activationRevision[slot] = revision;
        replacements++;
        installSpring(slot, definition, positionTolerance, velocityTolerance, finished);
        return revision;
    }

    /**
     * Retargets a live spring using the last accepted double-precision position and velocity.
     * If the replacement already satisfies its settling envelope, it snaps immediately.
     * A finished spring starts from its published float endpoint at rest. Failed springs and
     * tween handles require explicit restartSpring, since they have no admitted spring velocity.
     */
    public long retargetSpring(Handle handle, SpringDriver driver, double target,
                               double positionTolerance, double velocityTolerance) {
        int slot = requireSlot(handle);
        requireActive();
        if (kind[slot] != SPRING_KIND || status[slot] == FAILED) {
            throw new IllegalStateException("Retarget requires a live or finished spring");
        }
        int i = springs.index[slot];
        double position = i < 0 ? values[slot] : springs.position[i];
        double velocity = i < 0 ? 0.0 : springs.velocity[i];
        return restartSpring(handle, new ScalarSpring(driver, position, target, velocity),
                positionTolerance, velocityTolerance);
    }

    /** Last accepted velocity in value units/s; finished springs are at rest. */
    public double springVelocity(Handle handle) {
        int slot = requireSlot(handle);
        if (kind[slot] != SPRING_KIND || status[slot] == FAILED) throw new IllegalStateException("No spring velocity");
        int i = springs.index[slot];
        return i < 0 ? 0.0 : springs.velocity[i];
    }

    private static boolean validateSpring(ScalarSpring definition, double positionTolerance,
                                          double velocityTolerance) {
        Objects.requireNonNull(definition);
        finiteFloat(definition.from());
        finiteFloat(definition.target());
        return definition.canSettle(0L, positionTolerance, velocityTolerance);
    }

    private static float finiteFloat(double value) {
        float result = (float) value;
        if (!Float.isFinite(result)) throw new IllegalArgumentException("Animation output outside finite float range");
        return result;
    }

    private void ensureSprings() {
        if (springs == null) springs = new SpringBucket(capacity());
    }

    private void installSpring(int slot, ScalarSpring definition, double positionTolerance,
                               double velocityTolerance, boolean finished) {
        kind[slot] = SPRING_KIND;
        status[slot] = finished ? FINISHED : SCHEDULED;
        publish(slot, (float) (finished ? definition.target() : definition.from()), true);
        if (finished) enqueueTerminal(slot);
        else springs.add(slot, boundary.timeNanos(), definition, positionTolerance, velocityTolerance);
    }

    /** Starts an undelayed first-order track on the same owner and update boundary. */
    public Handle startExponential(ScalarExponential definition, double positionTolerance, double velocityTolerance) {
        requireOpen();
        requireActive();
        requireFreeSlot();
        boolean finished = validateExponential(definition, positionTolerance, velocityTolerance);
        ensureExponentials();
        Handle handle = admit();
        int slot = (int) handle.token;
        installExponential(slot, definition, positionTolerance, velocityTolerance, finished);
        dirty.add(slot);
        return handle;
    }

    /** Replaces any live track; invalid definitions leave the previous activation intact. */
    public long restartExponential(Handle handle, ScalarExponential definition,
                                   double positionTolerance, double velocityTolerance) {
        int slot = requireSlot(handle);
        requireActive();
        boolean finished = validateExponential(definition, positionTolerance, velocityTolerance);
        long revision = Math.incrementExact(activationRevision[slot]);
        ensureExponentials();
        detachSchedule(slot);
        terminal.remove(slot);
        activationRevision[slot] = revision;
        replacements++;
        installExponential(slot, definition, positionTolerance, velocityTolerance, finished);
        return revision;
    }

    /** Changes the target from the current position; velocity may change or a settled replacement may snap. */
    public long retargetSmoothing(Handle handle, ExponentialDriver driver, double target,
                                  double positionTolerance, double velocityTolerance) {
        int slot = requireExponentialSlot(handle);
        int i = exponentials.index[slot];
        double position = i < 0 ? values[slot] : exponentials.position[i];
        return restartExponential(handle, ScalarExponential.smoothing(driver, position, target),
                positionTolerance, velocityTolerance);
    }

    /** Changes the rate from the accepted position and velocity, snapping if the replacement is already settled. */
    public long retargetDecay(Handle handle, ExponentialDriver driver,
                              double positionTolerance, double velocityTolerance) {
        return restartExponential(handle, decayReplacement(handle, driver), positionTolerance, velocityTolerance);
    }

    private ScalarExponential decayReplacement(Handle handle, ExponentialDriver driver) {
        int slot = requireExponentialSlot(handle);
        int i = exponentials.index[slot];
        double position = i < 0 ? values[slot] : exponentials.position[i];
        double velocity = i < 0 ? 0.0 : exponentials.velocity[i];
        return ScalarExponential.decay(driver, position, velocity);
    }

    /** Last accepted velocity in value units/s; finished trajectories are at rest. */
    public double exponentialVelocity(Handle handle) {
        int slot = requireExponentialSlot(handle);
        int i = exponentials.index[slot];
        return i < 0 ? 0.0 : exponentials.velocity[i];
    }

    private int requireExponentialSlot(Handle handle) {
        int slot = requireSlot(handle);
        if (kind[slot] != EXPONENTIAL_KIND || status[slot] == FAILED) {
            throw new IllegalStateException("No live or finished exponential trajectory");
        }
        return slot;
    }

    private static boolean validateExponential(ScalarExponential definition, double pTolerance, double vTolerance) {
        Objects.requireNonNull(definition);
        finiteFloat(definition.from());
        finiteFloat(definition.target());
        return definition.canSettle(0L, pTolerance, vTolerance);
    }

    private void ensureExponentials() {
        if (exponentials == null) exponentials = new ExponentialBucket(capacity());
    }

    private void installExponential(int slot, ScalarExponential definition, double pTolerance,
                                    double vTolerance, boolean finished) {
        kind[slot] = EXPONENTIAL_KIND;
        status[slot] = finished ? FINISHED : SCHEDULED;
        publish(slot, (float) (finished ? definition.target() : definition.from()), true);
        if (finished) enqueueTerminal(slot);
        else exponentials.add(slot, boundary.timeNanos(), definition, pTolerance, vTolerance);
    }

    /**
     * Replaces the playback on a live handle at the last accepted boundary. The
     * replacement's initial sample is validated before the old schedule or queues
     * are changed. Restart revokes an undelivered terminal edge from the old activation.
     * Dirty output still coalesces by handle, not by activation.
     *
     * @return the new activation revision
     */
    public long restart(Handle handle, ScalarTimedTrack definition) {
        int slot = requireSlot(handle);
        requireActive();
        Objects.requireNonNull(definition);
        boolean finished = definition.timing().finished(0L);
        float value = finished ? definition.terminalValue() : definition.sample(0L);
        return replace(slot, definition, finished, value);
    }

    /**
     * Transitions from the current contributing sample at the last accepted boundary.
     * Uses one normal traversal with BOTH fill, no delay and a finite target.
     * Switching from a velocity-bearing driver drops its velocity. A positive-duration curve must
     * preserve the initial value; zero duration snaps.
     * For absent/failed outputs or an intentional initial jump use restart with an
     * explicit definition. Advance the store first if a newer clock sample is needed.
     *
     * @return the new activation revision; handle identity is unchanged
     */
    public long retarget(Handle handle, float target, long durationNanos, EasingCurve easing) {
        int slot = requireSlot(handle);
        requireActive();
        if (!contributes[slot] || !Float.isFinite(values[slot])) {
            throw new IllegalStateException("Retarget requires a contributing finite sample");
        }
        ScalarTimedTrack definition = new ScalarTween(values[slot], target,
                new PlaybackTiming(0L, durationNanos, 1L, PlaybackTiming.Direction.NORMAL,
                        PlaybackTiming.Fill.BOTH), easing);
        boolean finished = definition.timing().finished(0L);
        float value = finished ? definition.terminalValue() : definition.sample(0L);
        if (!finished && Float.compare(values[slot], value) != 0) {
            throw new IllegalArgumentException("Retarget curve changes the initial value");
        }
        return replace(slot, definition, finished, value);
    }

    private long replace(int slot, ScalarTimedTrack definition, boolean finished, float value) {
        long revision = Math.incrementExact(activationRevision[slot]);
        long bytes = AnimationMemoryBudget.timedBytes(definition);
        reserveActivation(bytes);
        try {
            ensureTimedStorage(definition);
        } catch (RuntimeException | Error failure) {
            reservation.shrink(bytes);
            throw failure;
        }
        detachSchedule(slot);
        activationBytes[slot] = bytes;
        terminal.remove(slot);
        activationRevision[slot] = revision;
        replacements++;
        kind[slot] = TIMED_KIND;
        status[slot] = finished ? FINISHED : SCHEDULED;
        publish(slot, value, finished ? definition.timing().fill().after() : !Float.isNaN(value));
        if (finished) enqueueTerminal(slot);
        else if (definition.timing().delayNanos() != 0L) addDormant(slot, boundary.timeNanos(), definition);
        else addActive(slot, boundary.timeNanos(), definition);
        return revision;
    }

    /**
     * Adopts the bound clock's current snapshot while preserving elapsed playback
     * time at the previous accepted boundary, including remaining delays. No samples
     * or events are emitted. This explicitly discards the intervening clock delta;
     * it is not a seek of individual tracks. If any rebased origin would lie outside
     * the admitted timestamp range, the entire operation is rejected without mutation.
     */
    public void reanchor() {
        requireOpen();
        requireActive();
        ClockSnapshot now = Objects.requireNonNull(clock.snapshot());
        if (now.equals(boundary)) return;
        long previous = boundary.timeNanos();
        long next = now.timeNanos();
        long maxElapsed = next + ClockSnapshot.MAX_ABS_NANOS;
        for (int i = 0; i < active; i++) validateReanchor(previous, origins[i], maxElapsed);
        for (int i = 0; i < dormant; i++) validateReanchor(previous, heapOrigin[i], maxElapsed);
        if (springs != null) {
            for (int i = 0; i < springs.size; i++) validateReanchor(previous, springs.origin[i], maxElapsed);
        }
        if (exponentials != null) {
            for (int i = 0; i < exponentials.size; i++) validateReanchor(previous, exponentials.origin[i], maxElapsed);
        }
        if (timelines != null) {
            for (int i = 0; i < timelines.size; i++) validateReanchor(previous, timelines.origin[i], maxElapsed);
        }
        for (int i = 0; i < active; i++) origins[i] = next - (previous - origins[i]);
        for (int i = 0; i < dormant; i++) {
            heapOrigin[i] = next - (previous - heapOrigin[i]);
            heapDeadline[i] = deadline(heapOrigin[i], dormantDelay(heapSlot[i], heapDefinition[i]));
        }
        if (springs != null) {
            for (int i = 0; i < springs.size; i++) springs.origin[i] = next - (previous - springs.origin[i]);
        }
        if (exponentials != null) {
            for (int i = 0; i < exponentials.size; i++) exponentials.origin[i] = next - (previous - exponentials.origin[i]);
        }
        if (timelines != null) {
            for (int i = 0; i < timelines.size; i++) timelines.origin[i] = next - (previous - timelines.origin[i]);
        }
        // Saturated deadlines can cease to tie after rebasing.
        for (int i = dormant / 2 - 1; i >= 0; i--) siftDown(i);
        boundary = now;
    }

    private static void validateReanchor(long previous, long origin, long maxElapsed) {
        if (previous - origin > maxElapsed) {
            throw new IllegalArgumentException("Reanchored origin outside animation clock range");
        }
    }

    /**
     * Advances active and due dormant tracks from one snapshot of the bound clock. Retained playback in
     * this store is forward-only: while tracks are scheduled, a backwards timestamp or
     * changed epoch is rejected before mutation. With no scheduled tracks a new boundary
     * can be adopted. Use reanchor to explicitly preserve playback across a discontinuity.
     * Inactive owners do not advance.
     *
     * @return number of active or due dormant tracks processed at the accepted boundary
     */
    public int advance() {
        requireOpen();
        lastVisited = 0;
        if (!owner.isActive()) return 0;
        ClockSnapshot now = Objects.requireNonNull(clock.snapshot());
        if (scheduledCount() != 0 && (now.epoch() != boundary.epoch() || now.timeNanos() < boundary.timeNanos())) {
            throw new IllegalStateException("Scheduled animations require a continuous forward clock");
        }
        if (now.equals(boundary)) return 0;
        boundary = now;
        acceptedBoundaries++;
        int visited = 0;
        int awakened = 0;
        // Process active tracks first so newly awakened survivors are not sampled twice.
        int i = 0;
        while (i < active) {
            visited++;
            int slot = denseSlot[i];
            if (sample(slot, origins[i], definitions[i], now.timeNanos(), i)) i++;
            else removeDense(i);
        }
        if (springs != null) {
            i = 0;
            while (i < springs.size) {
                visited++;
                if (sampleSpring(i, now.timeNanos())) i++;
                else springs.remove(i);
            }
        }
        if (exponentials != null) {
            i = 0;
            while (i < exponentials.size) {
                visited++;
                if (sampleExponential(i, now.timeNanos())) i++;
                else exponentials.remove(i);
            }
        }
        if (timelines != null) {
            i = 0;
            while (i < timelines.size) {
                visited++;
                if (sampleTimeline(timelines.slot[i], timelines.origin[i], now.timeNanos())) i++;
                else timelines.remove(i);
            }
        }
        while (dormant != 0 && heapDeadline[0] <= now.timeNanos()) {
            visited++;
            awakened++;
            int slot = heapSlot[0];
            long origin = heapOrigin[0];
            ScalarTimedTrack definition = heapDefinition[0];
            removeDormant(0);
            if (kind[slot] == TIMELINE_KIND) {
                if (sampleTimeline(slot, origin, now.timeNanos())) timelines.add(slot, origin);
            } else if (sample(slot, origin, definition, now.timeNanos(), -1)) addActive(slot, origin, definition);
        }
        lastVisited = visited;
        totalVisited += visited;
        totalAwakened += awakened;
        return visited;
    }

    private boolean sample(int slot, long origin, ScalarTimedTrack definition, long now, int dense) {
        long elapsed = now - origin;
        if (definition.timing().finished(elapsed)) {
            publish(slot, definition.terminalValue(), definition.timing().fill().after());
            status[slot] = FINISHED;
            enqueueTerminal(slot);
            return false;
        }
        try {
            float value = dense >= 0 && definition instanceof ScalarKeyframe keyframe
                    ? keyframe.sample(elapsed, keyframeCursors, dense) : definition.sample(elapsed);
            publish(slot, value, !Float.isNaN(value));
            return true;
        } catch (IllegalArgumentException failure) {
            publish(slot, Float.NaN, false);
            status[slot] = FAILED;
            enqueueTerminal(slot);
            return false;
        }
    }

    private boolean sampleSpring(int i, long now) {
        int slot = springs.slot[i];
        long elapsed = now - springs.origin[i];
        SpringDriver driver = springs.driver[i];
        try {
            if (driver.canSettle(springs.from[i], springs.target[i], springs.initialVelocity[i], elapsed,
                    springs.positionTolerance[i], springs.velocityTolerance[i])) {
                publish(slot, (float) springs.target[i], true);
                status[slot] = FINISHED;
                enqueueTerminal(slot);
                return false;
            }
            driver.sample(springs.from[i], springs.target[i], springs.initialVelocity[i], elapsed, springs.scratch, 0);
            float value = finiteFloat(springs.scratch[0]);
            springs.position[i] = springs.scratch[0];
            springs.velocity[i] = springs.scratch[1];
            publish(slot, value, true);
            return true;
        } catch (IllegalArgumentException failure) {
            publish(slot, Float.NaN, false);
            status[slot] = FAILED;
            enqueueTerminal(slot);
            return false;
        }
    }

    private boolean sampleExponential(int i, long now) {
        int slot = exponentials.slot[i];
        long elapsed = now - exponentials.origin[i];
        ScalarExponential definition = exponentials.definition[i];
        try {
            if (definition.canSettle(elapsed, exponentials.positionTolerance[i], exponentials.velocityTolerance[i])) {
                publish(slot, (float) definition.target(), true);
                status[slot] = FINISHED;
                enqueueTerminal(slot);
                return false;
            }
            definition.sample(elapsed, exponentials.scratch, 0);
            float value = finiteFloat(exponentials.scratch[0]);
            exponentials.position[i] = exponentials.scratch[0];
            exponentials.velocity[i] = exponentials.scratch[1];
            publish(slot, value, true);
            return true;
        } catch (IllegalArgumentException failure) {
            publish(slot, Float.NaN, false);
            status[slot] = FAILED;
            enqueueTerminal(slot);
            return false;
        }
    }

    private boolean sampleTimeline(int slot, long origin, long now) {
        TimelinePlayback playback = timelines.playback[slot];
        long elapsed = now - origin;
        try {
            if (playback.sample(elapsed)) dirty.add(slot);
            if (playback.pending.size() != 0) markerReady.add(slot);
            if (!playback.timeline.timing().finished(elapsed)) return true;
            status[slot] = FINISHED;
        } catch (IllegalArgumentException failure) {
            if (playback.clearOutputs()) dirty.add(slot);
            status[slot] = FAILED;
        }
        enqueueTerminal(slot);
        return false;
    }

    private void publish(int slot, float value, boolean contribution) {
        if (contributes[slot] != contribution || (contribution && Float.compare(values[slot], value) != 0)) {
            dirty.add(slot);
        }
        values[slot] = value;
        contributes[slot] = contribution;
    }

    private void addActive(int slot, long origin, ScalarTimedTrack definition) {
        int dense = active++;
        denseIndex[slot] = dense;
        denseSlot[dense] = slot;
        origins[dense] = origin;
        definitions[dense] = definition;
        if (keyframeCursors != null) keyframeCursors[dense] = 0;
    }

    private void addDormant(int slot, long origin, ScalarTimedTrack definition) {
        int i = dormant++;
        if (kind[slot] == TIMELINE_KIND) dormantTimelines++;
        long delay = dormantDelay(slot, definition);
        heapSlot[i] = slot;
        heapOrigin[i] = origin;
        heapDeadline[i] = deadline(origin, delay);
        heapDefinition[i] = definition;
        heapIndex[slot] = i;
        siftUp(i);
    }

    private long dormantDelay(int slot, ScalarTimedTrack definition) {
        return definition == null ? timelines.playback[slot].timeline.timing().delayNanos()
                : definition.timing().delayNanos();
    }

    private static long deadline(long origin, long delay) {
        return origin > Long.MAX_VALUE - delay ? Long.MAX_VALUE : origin + delay;
    }

    private boolean earlier(int a, int b) {
        return heapDeadline[a] < heapDeadline[b]
                || (heapDeadline[a] == heapDeadline[b] && heapSlot[a] < heapSlot[b]);
    }

    private void swapHeap(int a, int b) {
        int slot = heapSlot[a]; heapSlot[a] = heapSlot[b]; heapSlot[b] = slot;
        long deadline = heapDeadline[a]; heapDeadline[a] = heapDeadline[b]; heapDeadline[b] = deadline;
        long origin = heapOrigin[a]; heapOrigin[a] = heapOrigin[b]; heapOrigin[b] = origin;
        ScalarTimedTrack definition = heapDefinition[a]; heapDefinition[a] = heapDefinition[b]; heapDefinition[b] = definition;
        heapIndex[heapSlot[a]] = a;
        heapIndex[heapSlot[b]] = b;
    }

    private void siftUp(int i) {
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (!earlier(i, parent)) break;
            swapHeap(i, parent);
            i = parent;
        }
    }

    private void siftDown(int i) {
        while (i < dormant / 2) {
            int child = i * 2 + 1;
            if (child + 1 < dormant && earlier(child + 1, child)) child++;
            if (!earlier(child, i)) break;
            swapHeap(i, child);
            i = child;
        }
    }

    private void removeDormant(int i) {
        int removed = heapSlot[i];
        if (kind[removed] == TIMELINE_KIND) dormantTimelines--;
        int last = --dormant;
        if (i != last) swapHeap(i, last);
        heapDefinition[last] = null;
        heapIndex[removed] = -1;
        if (i != last) {
            if (i > 0 && earlier(i, (i - 1) >>> 1)) siftUp(i);
            else siftDown(i);
        }
    }

    public boolean isCurrent(Handle handle) {
        requireOpen();
        return find(handle) >= 0;
    }

    /** Returns the current playback activation, independently of slot generation. */
    public long activationRevision(Handle handle) { return activationRevision[requireSlot(handle)]; }

    /** Validates both retained handle identity and a previously captured playback activation. */
    public boolean isCurrent(Handle handle, long revision) {
        requireOpen();
        int slot = find(handle);
        return slot >= 0 && activationRevision[slot] == revision;
    }

    public Status status(Handle handle) {
        return switch (status[requireSlot(handle)]) {
            case SCHEDULED -> Status.SCHEDULED;
            case FINISHED -> Status.FINISHED;
            case FAILED -> Status.FAILED;
            default -> throw new IllegalStateException("Invalid live animation status");
        };
    }

    /** Last sample, including the exact terminal value independent of forwards fill. */
    public float value(Handle handle) { return values[requireScalarSlot(handle)]; }

    /** Whether the output participates in composition at the accepted boundary. */
    public boolean contributes(Handle handle) { return contributes[requireScalarSlot(handle)]; }

    private int requireScalarSlot(Handle handle) {
        int slot = requireSlot(handle);
        if (kind[slot] == TIMELINE_KIND) throw new IllegalStateException("Timeline has multiple local outputs");
        return slot;
    }

    /** Cancels scheduled playback or releases a retained output; stale/foreign handles return false. */
    public boolean release(Handle handle) {
        requireOpen();
        int slot = find(handle);
        if (slot < 0) return false;
        detachSchedule(slot);
        dirty.remove(slot);
        terminal.remove(slot);
        status[slot] = FREE;
        kind[slot] = TIMED_KIND;
        values[slot] = 0f;
        contributes[slot] = false;
        live--;
        releases++;
        // Never wrap a generation: an exhausted slot is permanently retired.
        if (generation[slot] != Integer.MAX_VALUE) {
            generation[slot]++;
            nextFree[slot] = freeHead;
            freeHead = slot;
        }
        return true;
    }

    private void detachSchedule(int slot) {
        if (denseIndex[slot] >= 0) removeDense(denseIndex[slot]);
        if (heapIndex[slot] >= 0) removeDormant(heapIndex[slot]);
        if (springs != null && springs.index[slot] >= 0) springs.remove(springs.index[slot]);
        if (exponentials != null && exponentials.index[slot] >= 0) exponentials.remove(exponentials.index[slot]);
        if (kind[slot] == TIMELINE_KIND) {
            if (timelines.index[slot] >= 0) timelines.remove(timelines.index[slot]);
            timelines.playback[slot] = null;
            markerReady.remove(slot);
            dirty.add(slot); // Shape of the retained output changes on driver replacement.
        }
        long bytes = activationBytes[slot];
        if (bytes != 0L) {
            reservation.shrink(bytes);
            activationBytes[slot] = 0L;
        }
    }

    private void removeDense(int dense) {
        int removed = denseSlot[dense];
        int last = --active;
        if (dense != last) {
            int moved = denseSlot[last];
            denseSlot[dense] = moved;
            origins[dense] = origins[last];
            definitions[dense] = definitions[last];
            if (keyframeCursors != null) keyframeCursors[dense] = keyframeCursors[last];
            denseIndex[moved] = dense;
        }
        definitions[last] = null;
        denseIndex[removed] = -1;
    }

    private int find(Handle handle) {
        if (handle == null || handle.scope != scope) return -1;
        int slot = (int) handle.token;
        int expectedGeneration = (int) (handle.token >>> 32);
        return slot >= 0 && slot < capacity() && generation[slot] == expectedGeneration && status[slot] != FREE
                ? slot : -1;
    }

    private int requireSlot(Handle handle) {
        requireOpen();
        int slot = find(handle);
        if (slot < 0) throw new IllegalArgumentException("Stale or foreign animation handle");
        return slot;
    }

    private void requireActive() {
        if (!owner.isActive()) throw new IllegalStateException("Inactive animation owner");
    }

    private void requireOpen() {
        owner.requireOpen();
        if (closed) throw new IllegalStateException("Closed scalar animation store");
    }

    @Override public void close() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Animation owner thread required");
        if (closed) return;
        closed = true;
        Arrays.fill(definitions, null);
        Arrays.fill(heapDefinition, null);
        keyframeCursors = null;
        springs = null;
        exponentials = null;
        timelines = null;
        markerReady = null;
        dirty.clear();
        terminal.clear();
        Arrays.fill(status, FREE);
        active = dormant = dormantTimelines = live = 0;
        freeHead = -1;
        reservation.close();
    }

    /** Dense active timeline origins and sparse variable-width retained outputs. */
    private static final class TimelineBucket {
        final int[] index, slot;
        final long[] origin;
        final TimelinePlayback[] playback;
        int size;

        TimelineBucket(int capacity) {
            index = new int[capacity];
            Arrays.fill(index, -1);
            slot = new int[capacity];
            origin = new long[capacity];
            playback = new TimelinePlayback[capacity];
        }

        void add(int sparse, long time) {
            int i = size++;
            index[sparse] = i;
            slot[i] = sparse;
            origin[i] = time;
        }

        void remove(int i) {
            int removed = slot[i];
            int last = --size;
            if (i != last) {
                int moved = slot[last];
                slot[i] = moved;
                index[moved] = i;
                origin[i] = origin[last];
            }
            index[removed] = -1;
        }
    }

    /** Spring-only columns; allocated on first spring admission, never during advance. */
    private static final class SpringBucket {
        final int[] index, slot;
        final long[] origin;
        final SpringDriver[] driver;
        final double[] from, target, initialVelocity, positionTolerance, velocityTolerance, position, velocity;
        final double[] scratch = new double[2];
        int size;

        SpringBucket(int capacity) {
            index = new int[capacity];
            Arrays.fill(index, -1);
            slot = new int[capacity];
            origin = new long[capacity];
            driver = new SpringDriver[capacity];
            from = new double[capacity];
            target = new double[capacity];
            initialVelocity = new double[capacity];
            positionTolerance = new double[capacity];
            velocityTolerance = new double[capacity];
            position = new double[capacity];
            velocity = new double[capacity];
        }

        void add(int sparse, long time, ScalarSpring definition, double pTolerance, double vTolerance) {
            int i = size++;
            index[sparse] = i;
            slot[i] = sparse;
            origin[i] = time;
            driver[i] = definition.driver();
            from[i] = position[i] = definition.from();
            target[i] = definition.target();
            initialVelocity[i] = velocity[i] = definition.initialVelocity();
            positionTolerance[i] = pTolerance;
            velocityTolerance[i] = vTolerance;
        }

        void remove(int i) {
            int removed = slot[i];
            int last = --size;
            if (i != last) {
                int moved = slot[last];
                slot[i] = moved;
                index[moved] = i;
                origin[i] = origin[last];
                driver[i] = driver[last];
                from[i] = from[last];
                target[i] = target[last];
                initialVelocity[i] = initialVelocity[last];
                positionTolerance[i] = positionTolerance[last];
                velocityTolerance[i] = velocityTolerance[last];
                position[i] = position[last];
                velocity[i] = velocity[last];
            }
            index[removed] = -1;
            driver[last] = null;
        }
    }

    private static final class ExponentialBucket {
        final int[] index, slot;
        final long[] origin;
        final ScalarExponential[] definition;
        final double[] positionTolerance, velocityTolerance, position, velocity;
        final double[] scratch = new double[2];
        int size;

        ExponentialBucket(int capacity) {
            index = new int[capacity];
            Arrays.fill(index, -1);
            slot = new int[capacity];
            origin = new long[capacity];
            definition = new ScalarExponential[capacity];
            positionTolerance = new double[capacity];
            velocityTolerance = new double[capacity];
            position = new double[capacity];
            velocity = new double[capacity];
        }

        void add(int sparse, long time, ScalarExponential track, double pTolerance, double vTolerance) {
            int i = size++;
            index[sparse] = i;
            slot[i] = sparse;
            origin[i] = time;
            definition[i] = track;
            positionTolerance[i] = pTolerance;
            velocityTolerance[i] = vTolerance;
            position[i] = track.from();
            velocity[i] = track.initialVelocity();
        }

        void remove(int i) {
            int removed = slot[i];
            int last = --size;
            if (i != last) {
                int moved = slot[last];
                slot[i] = moved;
                index[moved] = i;
                origin[i] = origin[last];
                definition[i] = definition[last];
                positionTolerance[i] = positionTolerance[last];
                velocityTolerance[i] = velocityTolerance[last];
                position[i] = position[last];
                velocity[i] = velocity[last];
            }
            index[removed] = -1;
            definition[last] = null;
        }
    }

    /** Intrusive bounded FIFO: at most one pending entry per live slot. */
    private static final class SlotQueue {
        private final int[] next, previous;
        private final boolean[] queued;
        private int head = -1, tail = -1, size;

        SlotQueue(int capacity) {
            next = new int[capacity];
            previous = new int[capacity];
            queued = new boolean[capacity];
        }

        void add(int slot) {
            if (queued[slot]) return;
            queued[slot] = true;
            size++;
            previous[slot] = tail;
            next[slot] = -1;
            if (tail < 0) head = slot;
            else next[tail] = slot;
            tail = slot;
        }

        void remove(int slot) {
            if (!queued[slot]) return;
            int before = previous[slot], after = next[slot];
            if (before < 0) head = after;
            else next[before] = after;
            if (after < 0) tail = before;
            else previous[after] = before;
            queued[slot] = false;
            size--;
        }

        int poll() {
            int slot = head;
            if (slot >= 0) remove(slot);
            return slot;
        }

        void clear() {
            Arrays.fill(queued, false);
            head = tail = -1;
            size = 0;
        }
    }
}
