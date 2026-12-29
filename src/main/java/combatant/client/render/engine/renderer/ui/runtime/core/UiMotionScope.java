/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.AnimationClock;
import combatant.client.runtime.animation.clock.ClockSnapshot;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.storage.ScalarAnimationStore;
import combatant.client.runtime.animation.storage.AnimationRuntime;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.util.logging.DebugLog;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.Objects;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline.Completion.CANCELLED;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline.Completion.FAILED;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline.Completion.FINISHED;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline.Completion.REDUCED_MOTION;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiFloatTimeline.Completion.REVOKED;

/**
 * Binds semantic signals and native float properties to the common retained animation store of a native
 * document root. Owner-thread only. Settled signals retain their semantic target, not
 * a live playback slot. One paint boundary is shared by all bound nodes.
 */
final class UiMotionScope implements AutoCloseable {
    private static final int CAPACITY = 4096;
    private static final int TIMELINE_MARKER_CAPACITY = 1024;
    private static final long NANOS_PER_MILLI = 1_000_000L;

    static long durationNanos(long millis) {
        return Math.min(Math.max(0L, millis), ClockSnapshot.MAX_ABS_NANOS / NANOS_PER_MILLI)
                * NANOS_PER_MILLI;
    }

    static final class Binding {
        private float target;
        private long duration;
        private EasingCurve curve;
        private ScalarAnimationStore.Handle handle;
        private UiAnimatedFloatTarget property;
        private ScalarReceipt receipt;

        Binding(float target, long duration, EasingCurve curve) {
            this.target = target;
            this.duration = duration;
            this.curve = curve;
        }

        boolean settled(float target, long duration, EasingCurve curve) {
            return handle == null && Float.compare(this.target, target) == 0
                    && this.duration == duration && this.curve == curve;
        }
    }

    private final UiState root;
    private final AnimationMemoryBudget budget;
    private final Thread thread = Thread.currentThread();
    private long sourceNanos;
    private boolean frameOpen, closed;
    private OwnerScope owner;
    private AnimationRuntime animationRuntime;
    private ScalarAnimationStore store;
    private Long2ObjectOpenHashMap<Binding> bindings;
    private Long2ObjectOpenHashMap<UiFloatTimeline> timelineGroups;
    private UiRuntime propertyRuntime;
    private long propertyRevision;
    private long propertyBehaviorRevision;

    UiMotionScope(UiState root, long sourceNanos) {
        this(root, sourceNanos, AnimationMemoryBudget.shared());
    }

    UiMotionScope(UiState root, long sourceNanos, AnimationMemoryBudget budget) {
        this.root = root;
        this.sourceNanos = sourceNanos;
        this.budget = Objects.requireNonNull(budget);
    }

    boolean owns(UiState state) { return root == state; }
    boolean isClosed() { return closed; }

    /** Profiler adapter: an unallocated native store has no sample. Never opens it. */
    boolean copyStatistics(ScalarAnimationStore.Statistics destination) {
        requireThread();
        if (closed || store == null) return false;
        store.copyStatistics(destination);
        return true;
    }

    void beginFrame(long now) {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("UI motion frame already open");
        advanceTo(now);
        frameOpen = true;
    }

    void endFrame() {
        requireThread();
        frameOpen = false;
    }

    /** Outside a paint boundary, explicit timestamp reads support native preview/tests. */
    void observe(long now) {
        requireOpen();
        if (!frameOpen) advanceTo(now);
    }

    private void advanceTo(long now) {
        fenceProperties();
        fenceScalarPolicies();
        fenceTimelinePolicies();
        long elapsed = now - sourceNanos;
        // A late observation cannot rewind an already accepted boundary.
        if (elapsed <= 0L) return;
        if (store != null) {
            animationRuntime.advanceBoundary(AnimationClock.Domain.RENDER, now);
            drain();
        }
        sourceNanos = now;
    }

    private void openStore() {
        if (store != null) return;
        var nextOwner = new OwnerScope(UiMotionScope.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        try {
            var nextRuntime = AnimationRuntime.open(nextOwner, budget);
            var nextBindings = new Long2ObjectOpenHashMap<Binding>();
            var nextStore = nextRuntime.openBoundary(AnimationClock.Domain.RENDER, sourceNanos, CAPACITY);
            animationRuntime = nextRuntime;
            bindings = nextBindings;
            store = nextStore;
            owner = nextOwner;
        } catch (RuntimeException | Error failure) {
            nextOwner.close();
            throw failure;
        }
    }

    float sample(Binding binding, float target, long duration, EasingCurve curve, long now) {
        observe(now);
        var handle = binding.handle;
        float value = handle == null ? binding.target : store.value(handle);
        if (Float.compare(binding.target, target) == 0 && binding.duration == duration
                && binding.curve == curve) return value;

        try {
            if (duration == 0L || Float.compare(value, target) == 0) {
                releaseTrack(binding);
                value = target;
            } else if (handle != null) {
                store.retarget(handle, target, duration, curve);
                value = store.value(handle);
            } else {
                openStore();
                if (store.liveCount() == store.capacity()) {
                    DebugLog.warnOnce("ui.motion.capacity", "[UI] Active motion capacity exhausted; snapping target");
                    value = target;
                } else {
                    var timing = new PlaybackTiming(0L, duration, 1L,
                            PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH);
                    handle = store.start(new ScalarTween(value, target, timing, curve));
                    binding.handle = handle;
                    bindings.put(handle.token(), binding);
                    value = store.value(handle);
                }
            }
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            if (binding.property != null) throw exhausted;
            DebugLog.warnOnce("ui.motion.budget", "[UI] Animation memory budget exhausted; snapping paint target");
            releaseTrack(binding);
            value = target;
        }
        binding.target = target;
        binding.duration = duration;
        binding.curve = curve;
        return value;
    }

    /** Native property ingress, outside the paint boundary. One owner per live indexed slot. */
    void animateProperty(UiRuntime runtime, UiNode node, String name, float target,
                         long duration, EasingCurve curve, long now) {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("Cannot register property motion during paint");
        Objects.requireNonNull(curve, "curve");
        if (!Float.isFinite(target)) throw new IllegalArgumentException("Non-finite property target");
        Binding binding = claimProperty(runtime, node, name, now);
        boolean replacing = binding.handle != null;
        if (node.environment(UiEnvironment.REDUCED_MOTION)) duration = 0L;
        try {
            float output = sample(binding, target, duration, curve, now);
            retireReceipt(binding, REVOKED);
            if (!binding.property.publish(binding, output) || binding.handle == null
                    || store.status(binding.handle) != ScalarAnimationStore.Status.SCHEDULED) release(binding);
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            if (!replacing) release(binding);
            throw exhausted;
        } catch (RuntimeException | Error failure) {
            release(binding);
            throw failure;
        }
    }

    /** Explicit shared playback; finite, continuously contributing property definitions only. */
    void playProperty(UiRuntime runtime, UiNode node, String name, ScalarPlayback playback, long now) {
        playProperty(runtime, node, name, playback, now, null);
    }

    /** One cold-path receipt cell per command admission, independent of store handle reuse. */
    void playProperty(UiRuntime runtime, UiNode node, String name, ScalarPlayback playback, long now,
                      ScalarReceipt receipt) {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("Cannot register property motion during paint");
        Objects.requireNonNull(playback, "playback");
        if (playback instanceof ScalarPlayback.Timed timed) {
            var definition = timed.definition();
            if (definition.timing().infinite() || definition.timing().fill() != PlaybackTiming.Fill.BOTH)
                throw new IllegalArgumentException("Native property playback requires finite timing and BOTH fill");
            // Validate the initial sample before replacing an existing activation.
            if (!definition.timing().finished(0L) && !Float.isFinite(definition.sample(0L)))
                throw new IllegalArgumentException("Non-finite initial property sample");
        }
        float terminal = playback.terminalValue();
        Binding binding = claimProperty(runtime, node, name, now);
        boolean replacing = binding.handle != null;
        try {
            if (node.environment(UiEnvironment.REDUCED_MOTION)) {
                retireReceipt(binding, REVOKED);
                binding.receipt = receipt;
                boolean accepted = binding.property.publish(binding, terminal);
                release(binding, accepted ? REDUCED_MOTION : REVOKED);
                return;
            }
            var handle = binding.handle;
            if (handle == null) {
                openStore();
                if (store.liveCount() == store.capacity()) {
                    DebugLog.warnOnce("ui.motion.capacity", "[UI] Active motion capacity exhausted; snapping target");
                    retireReceipt(binding, REVOKED);
                    binding.receipt = receipt;
                    boolean accepted = binding.property.publish(binding, terminal);
                    release(binding, accepted ? FAILED : REVOKED);
                    return;
                }
                handle = store.startPlayback(playback);
                binding.handle = handle;
                bindings.put(handle.token(), binding);
            } else {
                store.restartPlayback(handle, playback);
            }
            retireReceipt(binding, REVOKED);
            binding.receipt = receipt;
            binding.target = terminal;
            binding.duration = 0L;
            binding.curve = null; // Explicit playback must not match the convenience tween cache.
            finishPropertySample(binding, store.value(handle), false);
        } catch (AnimationMemoryBudget.Exhausted exhausted) {
            if (!replacing) release(binding, FAILED);
            throw exhausted;
        } catch (RuntimeException | Error failure) {
            release(binding, FAILED);
            throw failure;
        }
    }

    /** One shared playback and an exclusive lease for every local output. */
    UiFloatTimeline playTimeline(UiRuntime runtime, ScalarTimeline timeline, TimelineOutputBindings routing,
                                 java.util.List<UiFloatTimeline.Target> requested, long now) {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("Cannot register timeline during paint");
        Objects.requireNonNull(timeline);
        Objects.requireNonNull(routing);
        var targets = java.util.List.copyOf(requested);
        if (targets.isEmpty() || targets.size() > 256 || targets.size() != routing.targetCount())
            throw new IllegalArgumentException("Native timeline requires 1..256 targets");
        if (propertyRuntime != null && propertyRuntime != runtime)
            throw new IllegalStateException("Motion scope belongs to another document");
        observe(now);
        propertyRuntime = runtime;
        propertyRevision = runtime.treeRevision();
        boolean reduced = false;
        // Preflight every target before acquiring any lease or publishing a value.
        for (int i = 0; i < targets.size(); i++) {
            var target = targets.get(i);
            UiNode node = target.node();
            String name = target.property();
            if (!runtime.isLiveAnimationTarget(node) || name.isBlank()
                    || "disabled".equals(name) || "stateValues".equals(name))
                throw new IllegalArgumentException("Invalid timeline property target");
            for (int j = 0; j < i; j++) {
                var earlier = targets.get(j);
                if (earlier.node() == node && earlier.property().equals(name))
                    throw new IllegalArgumentException("Duplicate timeline property target");
            }
            Object initial = node.props().get(name);
            if (!(initial instanceof Float value) || !Float.isFinite(value)
                    || node.props().animationOwner(name) != null)
                throw new IllegalArgumentException("Timeline target must be an unleased finite Float: " + name);
            reduced |= node.environment(UiEnvironment.REDUCED_MOTION);
        }
        int markerCapacity = timeline.program().markerCount() == 0 ? 0 : TIMELINE_MARKER_CAPACITY;
        long scratchBytes = 512L + 4L * timeline.program().leafCount() + 8L * timeline.program().domainScratchSize()
                + 4L * routing.targetCount();
        var group = new UiFloatTimeline(this, targets.size(), markerCapacity, scratchBytes, budget);
        group.timeline = timeline;
        group.routing = routing;
        try {
            for (int i = 0; i < targets.size(); i++) {
                var target = targets.get(i);
                UiNode node = target.node();
                group.base[i] = (Float) node.props().get(target.property());
                int slot = node.bindDynamicProperty(target.property());
                UiProps props = node.props();
                group.targets[i] = new UiAnimatedFloatTarget(runtime, node, props, slot, propertyRevision, group.base[i]);
                props.claimAnimation(slot, group);
            }
            if (reduced) {
                long elapsed = timeline.timing().infinite() ? 0L : timeline.timing().endNanos();
                routing.sampleInto(timeline, elapsed, group.base, 0, group.output, 0, routing.newScratch());
                group.publish();
                releaseTimeline(group, REDUCED_MOTION);
                return group;
            }
            openStore();
            if (store.liveCount() == store.capacity()) throw new IllegalStateException("UI animation capacity exhausted");
            if (timelineGroups == null) timelineGroups = new Long2ObjectOpenHashMap<>();
            group.handle = store.startTimeline(timeline, routing, group.base, markerCapacity);
            group.activationRevision = store.activationRevision(group.handle);
            timelineGroups.put(group.handle.token(), group);
            publishTimeline(group);
            return group;
        } catch (RuntimeException | Error failure) {
            releaseTimeline(group, REVOKED);
            throw failure;
        }
    }

    private boolean currentTimeline(UiFloatTimeline group) {
        return group.isCurrent() && store.isCurrent(group.handle, group.activationRevision);
    }

    private void publishTimeline(UiFloatTimeline group) {
        if (!currentTimeline(group)) {
            releaseTimeline(group, REVOKED);
            return;
        }
        var status = store.status(group.handle);
        if (status == ScalarAnimationStore.Status.FAILED) {
            DebugLog.warnOnce("ui.motion.timeline.sample", "[UI] Timeline sampling failed; freezing accepted outputs");
            releaseTimeline(group, FAILED);
            return;
        }
        store.copyTimelineOutputs(group.handle, group.output, 0);
        if (!group.publish()) releaseTimeline(group, REVOKED);
        else if (status != ScalarAnimationStore.Status.SCHEDULED) releaseTimeline(group, FINISHED);
    }

    /** Cold-path admission check after observing the accepted boundary. */
    boolean hasPlaybackCapacity() {
        requireControlBoundary();
        return store == null || store.liveCount() < store.capacity();
    }

    void requireControlBoundary() {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("Cannot execute animation commands during paint");
    }

    int pendingTimelineMarkers(UiFloatTimeline group) {
        requireOpen();
        return currentTimeline(group) ? store.pendingTimelineMarkerCount(group.handle, group.activationRevision) : 0;
    }

    int drainTimelineMarkers(UiFloatTimeline group, TimelineMarkerBuffer destination) {
        requireOpen();
        if (!currentTimeline(group)) {
            releaseTimeline(group, REVOKED);
            destination.clear();
            return 0;
        }
        return store.drainTimelineMarkers(group.handle, group.activationRevision, destination);
    }

    /** Policy precedes advancing time: no synthetic marker crossings on a reduced-motion snap.
     * Only admitted native groups are visited, not the document tree or common store's dormant heap.
     */
    private void fenceTimelinePolicies() {
        if (timelineGroups == null || timelineGroups.isEmpty()) return;
        var iterator = timelineGroups.long2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            var group = iterator.next().getValue();
            UiFloatTimeline.Completion reason;
            if (!currentTimeline(group)) reason = REVOKED;
            else if (!group.reducedMotion()) continue;
            else {
                try {
                    group.sampleReducedEndpoint();
                    reason = group.publish() ? REDUCED_MOTION : REVOKED;
                } catch (IllegalArgumentException failure) {
                    DebugLog.warnOnce("ui.motion.timeline.reduced", "[UI] Reduced motion timeline endpoint failed");
                    reason = FAILED;
                }
            }
            iterator.remove();
            retireTimeline(group, reason);
        }
    }

    boolean cancelTimeline(UiFloatTimeline group, boolean restoreBase, long now) {
        requireThread();
        if (closed || group.scope != this) return false;
        if (frameOpen) throw new IllegalStateException("Cannot cancel timeline during paint");
        observe(now);
        if (group.scope != this) return false;
        boolean valid = currentTimeline(group);
        try {
            if (valid && restoreBase) {
                System.arraycopy(group.base, 0, group.output, 0, group.base.length);
                group.publish();
            }
            return valid;
        } finally { releaseTimeline(group, valid ? CANCELLED : REVOKED); }
    }

    private void releaseTimeline(UiFloatTimeline group, UiFloatTimeline.Completion reason) {
        if (group.scope != this) return;
        if (group.handle != null) timelineGroups.remove(group.handle.token());
        retireTimeline(group, reason);
    }

    private void retireTimeline(UiFloatTimeline group, UiFloatTimeline.Completion reason) {
        ScalarAnimationStore.TimelineFailure failure = null;
        if (group.handle != null && store.isCurrent(group.handle, group.activationRevision)) {
            if (reason == FINISHED || reason == FAILED || reason == REDUCED_MOTION) {
                int count = store.pendingTimelineMarkerCount(group.handle, group.activationRevision);
                if (count != 0) {
                    var batch = new TimelineMarkerBuffer(count);
                    store.drainTimelineMarkers(group.handle, group.activationRevision, batch);
                    group.retainMarkers(batch);
                }
                if (reason == FAILED) {
                    failure = store.timelineFailure(group.handle);
                    if (failure == null) failure = ScalarAnimationStore.TimelineFailure.OUTPUT;
                }
            }
            store.release(group.handle);
        }
        group.retire(reason, failure);
    }

    /** Retarget only a live physical activation; never allocate a lease on a miss. */
    boolean retargetProperty(UiRuntime runtime, UiNode node, String name, ScalarRetarget instruction, long now) {
        return retargetProperty(runtime, node, name, instruction, now, null);
    }

    boolean retargetProperty(UiRuntime runtime, UiNode node, String name, ScalarRetarget instruction, long now,
                             ScalarReceipt receipt) {
        Objects.requireNonNull(instruction, "instruction");
        Binding binding = findProperty(runtime, node, name, now);
        if (binding == null || receipt != null && binding.receipt != receipt) return false;
        // Validation and driver compatibility checks precede mutation in the common store.
        float endpoint = store.retargetPlayback(binding.handle, instruction);
        if (receipt == null) retireReceipt(binding, REVOKED);
        binding.target = endpoint;
        binding.duration = 0L;
        binding.curve = null;
        boolean reduced = node.environment(UiEnvironment.REDUCED_MOTION);
        finishPropertySample(binding, reduced ? endpoint : store.value(binding.handle), reduced);
        return true;
    }

    private void finishPropertySample(Binding binding, float output, boolean reduced) {
        boolean failed = store.status(binding.handle) == ScalarAnimationStore.Status.FAILED;
        if (!binding.property.publish(binding, failed ? binding.target : output)) release(binding, REVOKED);
        else if (failed) release(binding, FAILED);
        else if (reduced) release(binding, REDUCED_MOTION);
        else if (store.status(binding.handle) != ScalarAnimationStore.Status.SCHEDULED) release(binding, FINISHED);
    }

    /** Cancels only a current lease. Restore refers to the value before the first admission. */
    boolean cancelProperty(UiRuntime runtime, UiNode node, String name, boolean restoreBase, long now) {
        Binding binding = findProperty(runtime, node, name, now);
        if (binding == null) return false;
        boolean accepted = false;
        try {
            accepted = !restoreBase || binding.property.restoreBase(binding);
            return accepted;
        } finally {
            release(binding, accepted ? CANCELLED : REVOKED);
        }
    }

    /** Exact activation identity; native restarts on the same lease invalidate older command routes. */
    record PropertyActivation(long token, long revision) { }

    PropertyActivation propertyActivation(UiRuntime runtime, UiNode node, String name, long now) {
        Binding binding = findProperty(runtime, node, name, now);
        if (binding == null) return null;
        return new PropertyActivation(binding.handle.token(), store.activationRevision(binding.handle));
    }

    private Binding findProperty(UiRuntime runtime, UiNode node, String name, long now) {
        requireOpen();
        if (frameOpen) throw new IllegalStateException("Cannot change property motion during paint");
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Invalid animated float property");
        if (propertyRuntime != runtime) return null;
        observe(now);
        Object lease = node.props().animationOwner(name);
        if (!(lease instanceof Binding binding) || binding.handle == null || binding.property == null
                || !binding.property.isCurrent(binding) || bindings.get(binding.handle.token()) != binding) return null;
        return binding;
    }

    private Binding claimProperty(UiRuntime runtime, UiNode node, String name, long now) {
        if (name == null || name.isBlank() || "disabled".equals(name) || "stateValues".equals(name))
            throw new IllegalArgumentException("Invalid animated float property");
        if (propertyRuntime != null && propertyRuntime != runtime)
            throw new IllegalStateException("Motion scope belongs to another document");
        observe(now);
        propertyRuntime = runtime;
        propertyRevision = runtime.treeRevision();
        Object initial = node.props().get(name);
        if (!(initial instanceof Float value) || !Float.isFinite(value))
            throw new IllegalArgumentException("Animation requires an existing finite Float property: " + name);
        int slot = node.bindDynamicProperty(name);
        UiProps props = node.props();
        Object lease = props.animationOwner(slot);
        if (lease instanceof Binding existing && existing.property != null
                && existing.property.matches(runtime, node, props, slot)) return existing;
        if (lease != null) throw new IllegalStateException("Animated property already owned");
        var binding = new Binding(value, 0L, null);
        binding.property = new UiAnimatedFloatTarget(runtime, node, props, slot, propertyRevision, value);
        props.claimAnimation(slot, binding);
        return binding;
    }

    /** Cancel previous revision capabilities, even when the new boundary has no elapsed time. */
    private void fenceProperties() {
        if (propertyRuntime == null || propertyRevision == propertyRuntime.treeRevision()) return;
        if (bindings != null) {
            var stale = new ArrayList<Binding>();
            for (Binding binding : bindings.values()) if (binding.property != null) stale.add(binding);
            for (Binding binding : stale) release(binding);
        }
        if (timelineGroups != null && !timelineGroups.isEmpty()) {
            for (var group : new ArrayList<>(timelineGroups.values())) releaseTimeline(group, REVOKED);
        }
        propertyRevision = propertyRuntime.treeRevision();
    }

    /** Recheck admitted scalar properties only after an observed behavior-policy change. */
    private void fenceScalarPolicies() {
        if (propertyRuntime == null) return;
        long revision = propertyRuntime.environmentBehaviorRevision();
        if (propertyBehaviorRevision == revision) return;
        propertyBehaviorRevision = revision;
        if (bindings == null || bindings.isEmpty()) return;
        ArrayList<Binding> affected = null;
        for (Binding binding : bindings.values()) {
            var property = binding.property;
            if (property == null || property.isCurrent(binding) && !property.reducedMotion()) continue;
            if (affected == null) affected = new ArrayList<>();
            affected.add(binding);
        }
        if (affected == null) return;
        for (Binding binding : affected) {
            if (!binding.property.isCurrent(binding)) release(binding, REVOKED);
            else finishPropertySample(binding, binding.target, true);
        }
    }

    /** Dispatch dirty values only after the common store has completed its update. */
    private void drain() {
        long token;
        while ((token = store.pollTerminalToken()) != 0L) {
            var group = timelineGroups == null ? null : timelineGroups.get(token);
            if (group != null) { publishTimeline(group); continue; }
            Binding binding = bindings.get(token);
            if (binding == null || binding.handle == null || binding.handle.token() != token) {
                throw new IllegalStateException("Unbound UI motion completion");
            }
            boolean failed = store.status(binding.handle) == ScalarAnimationStore.Status.FAILED;
            if (failed) DebugLog.warnOnce("ui.motion.sample", "[UI] Motion sampling failed; snapping target");
            boolean accepted = binding.property == null || binding.property.publish(binding, binding.target);
            release(binding, !accepted ? REVOKED : failed ? FAILED : FINISHED);
        }
        while ((token = store.pollDirtyToken()) != 0L) {
            var group = timelineGroups == null ? null : timelineGroups.get(token);
            if (group != null) { publishTimeline(group); continue; }
            Binding binding = bindings.get(token);
            if (binding != null && binding.property != null
                    && !binding.property.publish(binding, store.value(binding.handle))) release(binding);
        }
    }

    void release(Binding binding) { release(binding, REVOKED); }

    private void release(Binding binding, UiFloatTimeline.Completion reason) {
        requireThread();
        retireReceipt(binding, reason);
        if (binding.property != null) binding.property.release(binding);
        releaseTrack(binding);
    }

    private static void retireReceipt(Binding binding, UiFloatTimeline.Completion reason) {
        if (binding.receipt != null) {
            binding.receipt.complete(reason);
            binding.receipt = null;
        }
    }

    /** Passive terminal cell: no target/owner references or callbacks. First reason wins. */
    static final class ScalarReceipt {
        private UiFloatTimeline.Completion completion;
        UiFloatTimeline.Completion completion() { return completion; }
        void complete(UiFloatTimeline.Completion reason) {
            if (completion == null) completion = Objects.requireNonNull(reason);
        }
    }

    private void releaseTrack(Binding binding) {
        var handle = binding.handle;
        binding.handle = null;
        if (handle == null || closed) return;
        bindings.remove(handle.token());
        store.release(handle);
    }

    int liveCount() { return store == null ? 0 : store.liveCount(); }

    private void requireThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI motion owner thread required");
    }

    private void requireOpen() {
        requireThread();
        if (closed) throw new IllegalStateException("UI motion scope retired");
    }

    @Override public void close() {
        requireThread();
        if (closed) return;
        closed = true;
        frameOpen = false;
        if (bindings != null) {
            for (Binding binding : bindings.values()) {
                retireReceipt(binding, REVOKED);
                if (binding.property != null) binding.property.release(binding);
            }
            bindings.clear();
        }
        if (timelineGroups != null) {
            for (var group : timelineGroups.values()) group.retire(REVOKED, null);
            timelineGroups.clear();
            timelineGroups = null;
        }
        propertyRuntime = null;
        try {
            if (owner != null) owner.close();
        } finally {
            owner = null;
            animationRuntime = null;
            store = null;
            bindings = null;
        }
    }
}
