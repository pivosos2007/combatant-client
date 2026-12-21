/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.animation.storage.ScalarAnimationStore;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import combatant.client.runtime.animation.transport.AnimationControlPacket;
import combatant.client.runtime.animation.transport.AnimationCommandMailbox;
import combatant.client.runtime.animation.transport.AnimationDefinitionTable;
import combatant.client.runtime.animation.transport.AnimationPlaybackPacket;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;

/**
 * Owner-thread control session for borrowed native timeline and scalar property capabilities. The host must close
 * on script reset/reload; native document ownership of playback remains independent.
 * No callbacks, script execution or clocks are invoked by the binary codec.
 */
public final class UiAnimationCommandSession implements AutoCloseable {
    private static final AtomicLong SESSION_IDS = new AtomicLong();
    private static final int MAX_ROUTES = 4096;
    private static final int MARKER_CAPACITY = 1024;

    /** Exact 64-bit identifiers, not JavaScript Number values. */
    public record Address(long session, long token, long revision) { }

    private record Route(UiFloatTimeline timeline, long revision) { }

    private enum DriverFamily { TIMED, SPRING, EXPONENTIAL }

    private static final class ScalarRoute {
        final UiRuntime runtime;
        final UiNode node;
        final String property;
        final UiMotionScope scope;
        final long treeRevision;
        UiMotionScope.PropertyActivation activation;
        UiMotionScope.ScalarReceipt receipt;
        DriverFamily family;
        long revision = TARGET_REVISION;

        ScalarRoute(UiRuntime runtime, UiNode node, String property, UiMotionScope scope) {
            this.runtime = runtime; this.node = node; this.property = property; this.scope = scope;
            treeRevision = runtime.treeRevision();
        }

        boolean live() {
            return !scope.isClosed() && treeRevision == runtime.treeRevision() && runtime.isLiveAnimationTarget(node);
        }
    }

    /** Admission-only capability. A successful PLAY consumes this route permanently. */
    private record TimelineTargetRoute(UiRuntime runtime, UiMotionScope scope, long treeRevision,
                                       List<UiFloatTimeline.Target> targets) {
        boolean live() {
            if (scope.isClosed() || treeRevision != runtime.treeRevision()) return false;
            for (var target : targets) if (!runtime.isLiveAnimationTarget(target.node())) return false;
            return true;
        }
    }

    private static final long TARGET_REVISION = 1L, PLAYED_REVISION = 2L;

    private final Thread owner = Thread.currentThread();
    private final long session = SESSION_IDS.updateAndGet(Math::incrementExact);
    private final int routeCapacity;
    private final AnimationMemoryBudget budget;
    private final AnimationMemoryBudget.Reservation sessionReservation;
    private AnimationMemoryBudget.Reservation definitionReservation;
    private final Long2ObjectOpenHashMap<Route> routes = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<ScalarRoute> scalarRoutes = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<TimelineTargetRoute> timelineTargets = new Long2ObjectOpenHashMap<>();
    private final AnimationControlPacket.CommandBatch commands;
    private final AnimationPlaybackPacket.Batch playbackCommands;
    private AnimationDefinitionTable definitions;
    private final AnimationControlPacket.ReceiptWriter receipts = new AnimationControlPacket.ReceiptWriter();
    private final TimelineMarkerBuffer markers;
    private long nextToken, lastRequest;
    private long routeCapacityRejections, markerReceipts, completionReceipts;
    private final long[] ackCounts = new long[AnimationPlaybackPacket.CAPACITY + 1];
    private AnimationCommandMailbox mailbox;
    private boolean closed;

    public UiAnimationCommandSession(int routeCapacity, int commandCapacity) {
        this(routeCapacity, commandCapacity, AnimationMemoryBudget.shared());
    }

    public UiAnimationCommandSession(int routeCapacity, int commandCapacity, AnimationMemoryBudget budget) {
        if (routeCapacity < 1 || routeCapacity > MAX_ROUTES || commandCapacity < 0 || commandCapacity > MAX_COMMANDS)
            throw new IllegalArgumentException("Invalid animation session capacity");
        this.routeCapacity = routeCapacity;
        this.budget = Objects.requireNonNull(budget);
        sessionReservation = budget.reserve(AnimationMemoryBudget.sessionBytes(routeCapacity, commandCapacity));
        try {
            commands = new AnimationControlPacket.CommandBatch(commandCapacity);
            playbackCommands = new AnimationPlaybackPacket.Batch(commandCapacity);
            markers = new TimelineMarkerBuffer(MARKER_CAPACITY);
        } catch (RuntimeException | Error failure) {
            sessionReservation.close();
            throw failure;
        }
    }

    public long sessionId() { requireOpen(); return session; }

    /** Caller-owned owner-thread diagnostics; does not collect events or advance a clock. */
    public static final class Statistics {
        private final long[] ackCounts = new long[AnimationPlaybackPacket.CAPACITY + 1];
        private int routeCapacity;
        private int timelineRoutes;
        private int scalarRoutes;
        private int pendingTargetGroups;
        private int definitions;
        private long session;
        private long definitionRevision;
        private long reservedBytes;
        private long routeCapacityRejections;
        private long markerReceipts;
        private long completionReceipts;

        /** Number of ACK records written with the given wire result code. */
        public long ackCount(int code) { return ackCounts[code]; }

        public int routeCapacity() { return routeCapacity; }
        public int timelineRoutes() { return timelineRoutes; }
        public int scalarRoutes() { return scalarRoutes; }
        public int pendingTargetGroups() { return pendingTargetGroups; }
        public int definitions() { return definitions; }
        public long session() { return session; }
        public long definitionRevision() { return definitionRevision; }
        public long reservedBytes() { return reservedBytes; }
        public long routeCapacityRejections() { return routeCapacityRejections; }
        public long markerReceipts() { return markerReceipts; }
        public long completionReceipts() { return completionReceipts; }
    }

    public void copyStatistics(Statistics destination) {
        requireOpen();
        destination.routeCapacity = routeCapacity;
        destination.timelineRoutes = routes.size();
        destination.scalarRoutes = scalarRoutes.size();
        destination.pendingTargetGroups = timelineTargets.size();
        destination.definitions = definitions == null ? 0 : definitions.size();
        destination.session = session;
        destination.definitionRevision = definitions == null ? 0 : definitions.revision();
        destination.reservedBytes = sessionReservation.bytes()
                + (definitionReservation == null ? 0 : definitionReservation.bytes())
                + (mailbox == null ? 0 : mailbox.reservedBytes());
        destination.routeCapacityRejections = routeCapacityRejections;
        destination.markerReceipts = markerReceipts;
        destination.completionReceipts = completionReceipts;
        System.arraycopy(ackCounts, 0, destination.ackCounts, 0, ackCounts.length);
    }

    /** Opens the session-owned bounded exchange; only the designated producer may offer or poll. */
    public AnimationCommandMailbox openMailbox(Thread producer, int slots, int inputBytes, int outputBytes) {
        requireOpen();
        if (mailbox != null && !mailbox.isClosed()) throw new IllegalStateException("Animation mailbox already open");
        return mailbox = new AnimationCommandMailbox(producer, slots, inputBytes, outputBytes, budget);
    }

    /**
     * Host calls before layout/paint at an accepted owner boundary. At most maxPackets are
     * dispatched, FIFO, using one timestamp. Direct session calls share the same request fence;
     * the host must not interleave them out of order with queued packets.
     */
    public int pumpMailbox(int maxPackets, long nowNanos) {
        requireOpen();
        if (maxPackets < 0 || maxPackets > AnimationCommandMailbox.MAX_SLOTS)
            throw new IllegalArgumentException("Invalid animation mailbox pump limit");
        var exchange = mailbox;
        if (exchange == null) return 0;
        int processed = 0;
        try {
            while (processed < maxPackets && exchange.begin()) {
                int bytes = 0;
                long definitionRevision = 0;
                var result = AnimationCommandMailbox.Result.OK;
                try {
                    switch (exchange.kind()) {
                        case DEFINITIONS -> definitionRevision = installDefinitions(exchange.request());
                        case PLAYBACK -> bytes = executePlayback(exchange.request(), exchange.response(), nowNanos);
                        case CONTROL -> bytes = execute(exchange.request(), exchange.response(), nowNanos);
                    }
                } catch (AnimationMemoryBudget.Exhausted exhausted) {
                    if (closed) throw exhausted;
                    result = AnimationCommandMailbox.Result.CAPACITY;
                } catch (IllegalArgumentException invalid) {
                    if (closed) throw invalid;
                    result = AnimationCommandMailbox.Result.INVALID_PACKET;
                } catch (IllegalStateException rejected) {
                    if (closed) throw rejected;
                    result = AnimationCommandMailbox.Result.REJECTED;
                }
                exchange.complete(result, bytes, definitionRevision);
                processed++;
            }
            return processed;
        } catch (RuntimeException | Error failure) {
            // Do not publish a partial response or retry a potentially executed batch.
            close();
            throw failure;
        }
    }

    /** Trusted host admission, not a wire command. One exclusive receipt consumer per timeline. */
    public Address register(UiFloatTimeline timeline) {
        requireOpen(); Objects.requireNonNull(timeline).requireControlBoundary();
        requireRouteCapacity();
        long token = Math.incrementExact(nextToken);
        long revision = Math.max(1L, timeline.activationRevision);
        var route = new Route(timeline, revision);
        var address = new Address(session, token, revision);
        timeline.claimControl(this);
        try {
            routes.put(token, route);
            nextToken = token;
            return address;
        } catch (RuntimeException | Error failure) {
            timeline.releaseControl(this);
            throw failure;
        }
    }

    private void requireRouteCapacity() {
        if (routes.size() + scalarRoutes.size() + timelineTargets.size() >= routeCapacity) {
            routeCapacityRejections++;
            throw new IllegalStateException("Animation route capacity exhausted");
        }
    }

    /** Transactional cold-path replacement; a malformed or older table never replaces the current one. */
    public long installDefinitions(ByteBuffer packet) {
        requireOpen();
        int bytes = Objects.requireNonNull(packet).remaining();
        if (bytes < AnimationDefinitionTable.HEADER_BYTES || bytes > AnimationDefinitionTable.MAX_BYTES)
            throw new IllegalArgumentException("Invalid definition packet size");
        var nextReservation = budget.reserve(AnimationMemoryBudget.definitionBytes(bytes));
        try {
            AnimationDefinitionTable next = AnimationDefinitionTable.decode(packet, session);
            if (definitions != null && next.revision() <= definitions.revision())
                throw new IllegalArgumentException("Replayed animation definition table");
            var previous = definitionReservation;
            definitions = next;
            definitionReservation = nextReservation;
            if (previous != null) previous.close();
            return next.revision();
        } catch (RuntimeException | Error failure) {
            nextReservation.close();
            throw failure;
        }
    }

    /** Trusted host admission. A scalar route may start only on a free slot or replace its own activation. */
    public Address registerScalarTarget(UiRuntime runtime, UiNode node, String property, long nowNanos) {
        requireOpen(); requireRouteCapacity();
        Objects.requireNonNull(runtime);
        if (!runtime.isLiveAnimationTarget(node) || property == null || property.isBlank()
                || "disabled".equals(property) || "stateValues".equals(property)
                || !(node.props().get(property) instanceof Float value) || !Float.isFinite(value)
                || node.props().animationOwner(property) != null)
            throw new IllegalArgumentException("Invalid or leased scalar animation target");
        UiMotionScope scope = runtime.root().state().ensureMotionScope(nowNanos);
        scope.requireControlBoundary();
        long token = Math.incrementExact(nextToken);
        scalarRoutes.put(token, new ScalarRoute(runtime, node, property, scope));
        nextToken = token;
        return new Address(session, token, 1L);
    }

    /** Drops routing only, without cancelling the native animation. Tokens are never reused. */
    public boolean forgetScalarTarget(Address address) {
        requireOpen(); Objects.requireNonNull(address);
        if (address.session() != session) return false;
        var route = scalarRoutes.get(address.token());
        if (route == null || route.revision != address.revision()) return false;
        scalarRoutes.remove(address.token());
        return true;
    }

    /** Trusted host admission. Targets are ordered by output index; no slot is claimed until PLAY_TIMELINE. */
    public Address registerTimelineTargets(UiRuntime runtime, List<UiFloatTimeline.Target> requested, long nowNanos) {
        requireOpen(); requireRouteCapacity();
        Objects.requireNonNull(runtime);
        var targets = List.copyOf(requested);
        if (targets.isEmpty() || targets.size() > 256)
            throw new IllegalArgumentException("Timeline requires 1..256 native targets");
        for (int i = 0; i < targets.size(); i++) {
            var target = targets.get(i);
            var node = target.node();
            String name = target.property();
            if (!runtime.isLiveAnimationTarget(node) || name.isBlank()
                    || "disabled".equals(name) || "stateValues".equals(name)
                    || !(node.props().get(name) instanceof Float value) || !Float.isFinite(value)
                    || node.props().animationOwner(name) != null)
                throw new IllegalArgumentException("Invalid or leased timeline target");
            for (int j = 0; j < i; j++) {
                var previous = targets.get(j);
                if (previous.node() == node && previous.property().equals(name))
                    throw new IllegalArgumentException("Duplicate timeline target");
            }
        }
        var scope = runtime.root().state().ensureMotionScope(nowNanos);
        scope.requireControlBoundary();
        long token = Math.incrementExact(nextToken);
        timelineTargets.put(token, new TimelineTargetRoute(runtime, scope, runtime.treeRevision(), targets));
        nextToken = token;
        return new Address(session, token, TARGET_REVISION);
    }

    /** PLAY/RETARGET/PLAY_TIMELINE with the same replay fence and ACK layout as control commands. */
    public int executePlayback(ByteBuffer input, ByteBuffer output, long nowNanos) {
        requireOpen();
        playbackCommands.decode(input, session);
        long previous = lastRequest;
        for (int i = 0; i < playbackCommands.size(); i++) {
            long request = playbackCommands.request(i);
            if (request <= previous) throw new IllegalArgumentException("Replayed or unordered animation request");
            previous = request;
            ScalarRoute route = scalarRoutes.get(playbackCommands.token(i));
            if (route != null && playbackCommands.revision(i) == route.revision && route.live())
                route.scope.requireControlBoundary();
            var group = timelineTargets.get(playbackCommands.token(i));
            if (group != null && playbackCommands.revision(i) == TARGET_REVISION && group.live())
                group.scope().requireControlBoundary();
        }
        receipts.begin(output, session, playbackCommands.size());
        try {
            for (int i = 0; i < playbackCommands.size(); i++) {
                long request = playbackCommands.request(i), token = playbackCommands.token(i);
                long revision = playbackCommands.revision(i);
                lastRequest = request;
                ScalarRoute route = scalarRoutes.get(token);
                var group = timelineTargets.get(token);
                int result;
                long nextRevision = 0L;
                if (group != null && revision == TARGET_REVISION && group.live()) {
                    result = dispatchTimeline(group, token, i, nowNanos);
                    if (result == OK) nextRevision = PLAYED_REVISION;
                } else if (route != null && revision == route.revision && route.live()) {
                    boolean play = playbackCommands.opcode(i) == AnimationPlaybackPacket.PLAY;
                    long candidate = play ? Math.incrementExact(route.revision) : route.revision;
                    result = dispatchPlayback(route, i, nowNanos);
                    if (result == OK && play) nextRevision = route.revision = candidate;
                } else result = STALE;
                // Successful PLAY/PLAY_TIMELINE admission returns the new control revision in payload C.
                writeAck(request, token, revision, result, 0, nextRevision);
            }
            return receipts.finish();
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        } finally { receipts.abort(); }
    }

    private int dispatchTimeline(TimelineTargetRoute route, long token, int index, long now) {
        if (playbackCommands.opcode(index) != AnimationPlaybackPacket.PLAY_TIMELINE)
            return AnimationPlaybackPacket.INVALID_DEFINITION;
        var table = definitions;
        if (table == null || table.revision() != playbackCommands.tableRevision(index)) return STALE;
        var definition = table.timeline(playbackCommands.definition(index));
        if (definition == null || definition.routing().targetCount() != route.targets().size())
            return AnimationPlaybackPacket.INVALID_DEFINITION;
        route.scope().observe(now);
        if (!route.live()) return STALE;
        boolean reduced = false;
        for (var target : route.targets()) {
            var node = target.node();
            if (node.props().animationOwner(target.property()) != null) return AnimationPlaybackPacket.CONFLICT;
            if (!(node.props().get(target.property()) instanceof Float value) || !Float.isFinite(value))
                return AnimationPlaybackPacket.INVALID_DEFINITION;
            reduced |= node.environment(UiEnvironment.REDUCED_MOTION);
        }
        if (!reduced && !route.scope().hasPlaybackCapacity()) return AnimationPlaybackPacket.CAPACITY;
        UiFloatTimeline timeline;
        try {
            timeline = route.runtime().playFloatTimeline(definition.timeline(), definition.routing(), route.targets(), now);
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            return AnimationPlaybackPacket.CAPACITY;
        } catch (IllegalArgumentException invalid) {
            return AnimationPlaybackPacket.INVALID_DEFINITION;
        }
        timeline.claimControl(this);
        try {
            routes.put(token, new Route(timeline, PLAYED_REVISION));
            timelineTargets.remove(token);
        } catch (RuntimeException | Error failure) {
            routes.remove(token);
            timeline.releaseControl(this);
            throw failure;
        }
        return OK;
    }

    private int dispatchPlayback(ScalarRoute route, int index, long now) {
        if (playbackCommands.opcode(index) == AnimationPlaybackPacket.PLAY_TIMELINE)
            return AnimationPlaybackPacket.INVALID_DEFINITION;
        AnimationDefinitionTable table = definitions;
        if (table == null || table.revision() != playbackCommands.tableRevision(index)) return STALE;
        long id = playbackCommands.definition(index);
        boolean play = playbackCommands.opcode(index) == AnimationPlaybackPacket.PLAY;
        var playback = play ? table.playback(id) : null;
        var retarget = play ? null : table.retarget(id);
        if (play ? playback == null : retarget == null) return AnimationPlaybackPacket.INVALID_DEFINITION;
        // Observe first: a previous activation can complete at this boundary. Do not write through
        // a native restart, another route's lease, or a timeline group occupying the same property.
        var current = observeScalar(route, now);
        Object lease = route.node.props().animationOwner(route.property);
        if (lease != null && (current == null || !current.equals(route.activation)))
            return AnimationPlaybackPacket.CONFLICT;
        if (play && route.receipt != null) return ACTIVE; // Collect/cancel the previous logical playback first.
        if (!play && (current == null || route.receipt == null || route.receipt.completion() != null)) return INACTIVE;
        if (!play && route.family != (retarget instanceof ScalarRetarget.Spring
                ? DriverFamily.SPRING : DriverFamily.EXPONENTIAL)) return AnimationPlaybackPacket.INVALID_DEFINITION;
        try {
            if (play) {
                if (!route.node.environment(UiEnvironment.REDUCED_MOTION) && !route.scope.hasPlaybackCapacity())
                    return AnimationPlaybackPacket.CAPACITY;
                var receipt = new UiMotionScope.ScalarReceipt();
                route.scope.playProperty(route.runtime, route.node, route.property, playback, now, receipt);
                route.receipt = receipt;
                route.family = switch (playback) {
                    case ScalarPlayback.Timed ignored -> DriverFamily.TIMED;
                    case ScalarPlayback.Spring ignored -> DriverFamily.SPRING;
                    case ScalarPlayback.Exponential ignored -> DriverFamily.EXPONENTIAL;
                };
            }
            else if (!route.scope.retargetProperty(route.runtime, route.node, route.property, retarget, now,
                    route.receipt)) return INACTIVE;
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            return AnimationPlaybackPacket.CAPACITY;
        } catch (IllegalArgumentException invalid) {
            return AnimationPlaybackPacket.INVALID_DEFINITION;
        }
        route.activation = route.scope.propertyActivation(route.runtime, route.node, route.property, now);
        return OK;
    }

    /**
     * Decode the complete batch before dispatch. Request IDs strictly increase per session;
     * retry OUTPUT_FULL with a fresh request ID. The host supplies one accepted timestamp.
     * One ACK per command, followed by its markers and optional terminal receipt.
     * Caller publishes only the returned byte span. Input/output may alias after detachment.
     */
    public int execute(ByteBuffer input, ByteBuffer output, long nowNanos) {
        requireOpen();
        commands.decode(input, session);
        long previous = lastRequest;
        for (int i = 0; i < commands.size(); i++) {
            long request = commands.request(i);
            if (request <= previous) throw new IllegalArgumentException("Replayed or unordered animation request");
            previous = request;
            Route route = routes.get(commands.token(i));
            if (route != null && route.revision == commands.revision(i)) route.timeline.requireControlBoundary();
            ScalarRoute scalar = scalarRoutes.get(commands.token(i));
            if (scalar != null && commands.revision(i) == scalar.revision && scalar.live())
                scalar.scope.requireControlBoundary();
        }
        receipts.begin(output, session, commands.size());
        try {
            for (int i = 0; i < commands.size(); i++) {
                long request = commands.request(i), token = commands.token(i), revision = commands.revision(i);
                lastRequest = request;
                Route route = routes.get(token);
                if (route == null || route.revision != revision) {
                    var scalar = scalarRoutes.get(token);
                    if (scalar != null && revision == scalar.revision) {
                        controlScalar(i, request, token, revision, scalar, nowNanos);
                        continue;
                    }
                    var pending = timelineTargets.get(token);
                    if (pending != null && revision == TARGET_REVISION) {
                        if (commands.opcode(i) == FORGET) {
                            timelineTargets.remove(token);
                            ack(request, token, revision, OK);
                        } else ack(request, token, revision, pending.live() ? INACTIVE : STALE);
                    } else ack(request, token, revision, STALE);
                    continue;
                }
                UiFloatTimeline timeline = route.timeline;
                switch (commands.opcode(i)) {
                    case COLLECT -> collect(i, request, token, revision, timeline);
                    case CANCEL_KEEP, CANCEL_RESTORE -> ack(request, token, revision,
                            timeline.cancel(commands.opcode(i) == CANCEL_RESTORE, nowNanos) ? OK : INACTIVE);
                    case FORGET -> {
                        if (timeline.isActive()) ack(request, token, revision, ACTIVE);
                        else {
                            routes.remove(token);
                            timeline.releaseControl(this);
                            ack(request, token, revision, OK);
                        }
                    }
                    default -> throw new IllegalStateException("Unvalidated animation opcode");
                }
            }
            return receipts.finish();
        } catch (RuntimeException | Error failure) {
            // An unexpected failure after dispatch is not a replayable transaction.
            // Fence the session rather than silently accepting a retry of consumed events.
            close();
            throw failure;
        } finally { receipts.abort(); }
    }

    /** Observe the owner boundary before examining the exact activation, never follow a foreign restart. */
    private UiMotionScope.PropertyActivation observeScalar(ScalarRoute route, long now) {
        var current = route.live()
                ? route.scope.propertyActivation(route.runtime, route.node, route.property, now) : null;
        if (route.receipt != null && route.receipt.completion() == null
                && (current == null || !current.equals(route.activation))) route.receipt.complete(UiFloatTimeline.Completion.REVOKED);
        return current;
    }

    private void controlScalar(int index, long request, long token, long revision, ScalarRoute route, long now) {
        var current = observeScalar(route, now);
        boolean active = route.receipt != null && route.receipt.completion() == null
                && current != null && current.equals(route.activation);
        switch (commands.opcode(index)) {
            case COLLECT -> {
                var completion = route.receipt == null ? null : route.receipt.completion();
                if (completion != null && receipts.remaining() - (commands.size() - index) < 1) {
                    writeAck(request, token, revision, OUTPUT_FULL, 2, 0);
                    return;
                }
                ack(request, token, revision, OK);
                if (completion != null) {
                    receipts.write(request, token, revision, COMPLETION, completionCode(completion),
                            completion == UiFloatTimeline.Completion.FAILED ? OUTPUT_FAILURE : NO_FAILURE, 0, 0, 0);
                    completionReceipts++;
                    route.receipt = null;
                    route.activation = null;
                }
            }
            case CANCEL_KEEP, CANCEL_RESTORE -> ack(request, token, revision,
                    active && route.scope.cancelProperty(route.runtime, route.node, route.property,
                            commands.opcode(index) == CANCEL_RESTORE, now) ? OK : INACTIVE);
            case FORGET -> {
                // Do not silently drop an outstanding terminal receipt on the wire.
                if (active || route.receipt != null) ack(request, token, revision, ACTIVE);
                else {
                    scalarRoutes.remove(token);
                    ack(request, token, revision, OK);
                }
            }
            default -> throw new IllegalStateException("Unvalidated animation opcode");
        }
    }

    private void collect(int index, long request, long token, long revision, UiFloatTimeline timeline) {
        int count = timeline.pendingMarkers(this);
        // Reserve one ACK for every remaining command and one possible terminal receipt.
        int spare = receipts.remaining() - (commands.size() - index);
        if (spare < count + 1) {
            writeAck(request, token, revision, OUTPUT_FULL, count + 2, 0);
            return;
        }
        timeline.drainMarkers(this, markers);
        var completion = timeline.pollCompletion(this);
        ack(request, token, revision, OK);
        for (int i = 0; i < markers.size(); i++) {
            receipts.write(request, token, revision, MARKER, 0, markers.id(i), markers.markerIndex(i),
                    markers.iteration(i), markers.elapsedNanos(i));
            markerReceipts++;
        }
        if (completion != null) {
            receipts.write(request, token, revision, COMPLETION, completionCode(completion),
                    failureCode(timeline.failure()), 0, 0, 0);
            completionReceipts++;
        }
    }

    private void ack(long request, long token, long revision, int code) {
        writeAck(request, token, revision, code, 0, 0);
    }

    private void writeAck(long request, long token, long revision, int code, int payload, long nextRevision) {
        receipts.write(request, token, revision, ACK, code, payload, 0, nextRevision, 0);
        ackCounts[code]++;
    }

    private static int completionCode(UiFloatTimeline.Completion completion) {
        return switch (completion) {
            case FINISHED -> FINISHED;
            case CANCELLED -> CANCELLED;
            case REVOKED -> REVOKED;
            case REDUCED_MOTION -> REDUCED_MOTION;
            case FAILED -> FAILED;
        };
    }

    private static int failureCode(ScalarAnimationStore.TimelineFailure failure) {
        if (failure == null) return NO_FAILURE;
        return switch (failure) {
            case MARKER_CAPACITY -> AnimationControlPacket.MARKER_CAPACITY;
            case OUTPUT -> OUTPUT_FAILURE;
        };
    }

    private void requireThread() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Animation session owner thread required");
    }

    private void requireOpen() {
        requireThread();
        if (closed) throw new IllegalStateException("Animation command session closed");
    }

    /** Revokes routing and returns receipt ownership to native callers; does not advance or cancel playback. */
    @Override public void close() {
        requireThread();
        if (closed) return;
        closed = true;
        if (mailbox != null) mailbox.close();
        mailbox = null;
        for (Route route : routes.values()) route.timeline.releaseControl(this);
        routes.clear();
        scalarRoutes.clear();
        timelineTargets.clear();
        definitions = null;
        if (definitionReservation != null) definitionReservation.close();
        definitionReservation = null;
        markers.clear();
        sessionReservation.close();
    }
}
