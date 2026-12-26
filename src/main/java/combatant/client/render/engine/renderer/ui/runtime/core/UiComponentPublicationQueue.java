/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;

/** Document-owned dirty worklist; index active transitive inputs at admission and selector boundaries. */
final class UiComponentPublicationQueue {
    private final LinkedHashMap<UiComponentIdentity, ArrayList<UiComponentFloatBinding>> registered = new LinkedHashMap<>();
    private final IdentityHashMap<UiComponentIdentity.Cell, ArrayList<UiComponentFloatBinding>> byInput = new IdentityHashMap<>();
    private final IdentityHashMap<UiComponentFloatBinding, UiComponentIdentity.Cell[]> inputsByBinding = new IdentityHashMap<>();
    private ArrayList<UiComponentFloatBinding> pending = new ArrayList<>();
    private ArrayList<UiComponentFloatBinding> batch = new ArrayList<>();
    private final IdentityHashMap<UiComponentIdentity, ArrayList<TrackedEffect>> registeredEffects = new IdentityHashMap<>();
    private final IdentityHashMap<UiComponentIdentity.Cell, ArrayList<TrackedEffect>> effectsByInput = new IdentityHashMap<>();
    private ArrayList<TrackedEffect> pendingEffects = new ArrayList<>();
    private ArrayList<TrackedEffect> effectBatch = new ArrayList<>();
    private long observedTreeRevision = Long.MIN_VALUE;
    private boolean draining;

    /** All semantic identities sharing a native root also share its destination slots.
     * A suspended writer retains its claim until close; only the exact replacement may be excluded.
     */
    static void requireAvailable(UiNode target, String first, String second, UiComponentFloatBinding replacing) {
        for (var identity : target.componentIdentities()) {
            var queue = identity.publicationQueue();
            if (queue == null) continue;
            var bindings = queue.registered.get(identity);
            if (bindings == null) continue;
            for (int i = 0; i < bindings.size(); i++) {
                var existing = bindings.get(i);
                if (existing == replacing) continue;
                if (existing.claims(first)) throw conflict(first, identity);
                if (second != null && existing.claims(second)) throw conflict(second, identity);
            }
        }
    }

    /** Only identities retained on this candidate root may carry scoped scalar outputs forward. */
    static void preserveScopedOutputs(UiNode target, UiProps previous) {
        if (previous == null || previous == target.props()) return;
        for (var identity : target.componentIdentities()) {
            var queue = identity.publicationQueue();
            if (queue == null) continue;
            var bindings = queue.registered.get(identity);
            if (bindings == null) continue;
            for (int i = 0; i < bindings.size(); i++) bindings.get(i).preserveScopedOutput(target, previous);
        }
    }

    /** Owner-thread storage replacement; reconciliation uses the tree revision fence. */
    static void invalidateStorage(UiNode root) {
        var identities = root.componentIdentities();
        for (int i = 0; i < identities.size(); i++) {
            var identity = identities.get(i);
            var queue = identity.publicationQueue();
            if (queue == null) continue;
            var bindings = queue.registered.get(identity);
            if (bindings == null) continue;
            for (int j = 0; j < bindings.size(); j++) queue.enqueue(bindings.get(j));
        }
    }

    private static IllegalArgumentException conflict(String property, UiComponentIdentity owner) {
        return new IllegalArgumentException("UI reactive destination already claimed: " + property
                + " by component " + owner.instanceId());
    }

    void requireIdle() {
        if (draining) throw new IllegalStateException("Cannot transfer UI writer during publication");
    }

    void prepareActivation(UiComponentFloatBinding binding) {
        requireIdle();
        if (!inputsByBinding.containsKey(binding))
            throw new IllegalStateException("Unregistered UI replacement writer");
        enqueue(binding);
    }

    void register(UiComponentIdentity component, UiComponentFloatBinding binding) {
        binding.validateRegistration();
        var inputs = binding.publicationInputs();
        component.attachPublicationQueue(this);
        try {
            registered.computeIfAbsent(component, ignored -> new ArrayList<>(1)).add(binding);
            inputsByBinding.put(binding, inputs);
            for (var input : inputs) byInput.computeIfAbsent(input, ignored -> new ArrayList<>(1)).add(binding);
            binding.attachPublicationQueue(this);
            enqueue(binding);
        } catch (RuntimeException | Error failure) {
            unregister(component, binding);
            throw failure;
        }
    }

    void unregister(UiComponentIdentity component, UiComponentFloatBinding binding) {
        pending.remove(binding);
        binding.clearPublicationPending();
        // Never mutate the in-flight batch from a projection or retirement callback.
        var inputs = inputsByBinding.remove(binding);
        if (inputs != null) {
            for (var input : inputs) {
                removeInput(input, binding);
            }
        }
        var bindings = registered.get(component);
        if (bindings != null) {
            bindings.remove(binding);
            if (!bindings.isEmpty()) return;
            registered.remove(component);
        }
        if (!registeredEffects.containsKey(component)) component.detachPublicationQueue(this);
    }

    /** An effect registration is owned by its existing EffectCell; no per-rebind scope entry. */
    static final class TrackedEffect {
        final UiComponentPublicationQueue queue;
        final UiComponentIdentity component;
        final UiComponentIdentity.EffectCell slot;
        final UiComponentIdentity.Cell[] dependencies;
        UiComponentIdentity.Cell[] inputs;
        final long[] acceptedRevisions, sampledRevisions;
        final java.util.function.Consumer<combatant.client.runtime.OwnerScope> setup;
        boolean pending, routeDirty, initialized;

        TrackedEffect(UiComponentPublicationQueue queue, UiComponentIdentity component,
                UiComponentIdentity.EffectCell slot, UiComponentIdentity.Cell[] inputs,
                java.util.function.Consumer<combatant.client.runtime.OwnerScope> setup) {
            this.queue = queue;
            this.component = component;
            this.slot = slot;
            this.dependencies = inputs;
            this.inputs = collectEffectInputs(inputs);
            this.acceptedRevisions = new long[inputs.length];
            this.sampledRevisions = new long[inputs.length];
            this.setup = setup;
        }

        boolean active() { return slot.ownsTracked(this) && component.acceptsInput(); }

        /** Refresh all declared outputs before replacing an activation. A failed evaluation
         * leaves its previous scope and accepted revisions untouched.
         */
        boolean sampleChanged() {
            boolean changed = !initialized;
            for (int i = 0; i < dependencies.length; i++) {
                sampledRevisions[i] = dependencies[i].revision();
                changed |= sampledRevisions[i] != acceptedRevisions[i];
            }
            return changed;
        }

        void acceptSample() {
            System.arraycopy(sampledRevisions, 0, acceptedRevisions, 0, sampledRevisions.length);
            initialized = true;
        }
    }

    /** The same active transitive graph used by property publication; shared leaves are indexed once. */
    private static UiComponentIdentity.Cell[] collectEffectInputs(UiComponentIdentity.Cell[] dependencies) {
        var visited = new IdentityHashMap<UiComponentIdentity.Cell, Boolean>();
        var inputs = new ArrayList<UiComponentIdentity.Cell>();
        for (var dependency : dependencies) dependency.collectInputs(visited, inputs);
        return inputs.toArray(UiComponentIdentity.Cell[]::new);
    }

    private void refreshEffectInputs(TrackedEffect effect) {
        if (!effect.routeDirty) return;
        var next = collectEffectInputs(effect.dependencies);
        for (var input : effect.inputs) {
            if (contains(next, input)) continue;
            var consumers = effectsByInput.get(input);
            if (consumers != null) {
                consumers.remove(effect);
                if (consumers.isEmpty()) effectsByInput.remove(input);
            }
        }
        for (var input : next) {
            if (!contains(effect.inputs, input))
                effectsByInput.computeIfAbsent(input, ignored -> new ArrayList<>(1)).add(effect);
        }
        effect.inputs = next;
        effect.routeDirty = false;
    }

    void registerEffect(TrackedEffect effect) {
        effect.component.attachPublicationQueue(this);
        try {
            registeredEffects.computeIfAbsent(effect.component, ignored -> new ArrayList<>(1)).add(effect);
            for (var input : effect.inputs) effectsByInput.computeIfAbsent(input, ignored -> new ArrayList<>(1)).add(effect);
            enqueueEffect(effect);
        } catch (RuntimeException | Error failure) {
            unregisterEffect(effect);
            throw failure;
        }
    }

    void unregisterEffect(TrackedEffect effect) {
        pendingEffects.remove(effect);
        effect.pending = false;
        // Never remove from a captured batch: the slot identity fences stale entries.
        for (var input : effect.inputs) {
            var consumers = effectsByInput.get(input);
            if (consumers == null) continue;
            consumers.remove(effect);
            if (consumers.isEmpty()) effectsByInput.remove(input);
        }
        var effects = registeredEffects.get(effect.component);
        if (effects != null) {
            effects.remove(effect);
            if (!effects.isEmpty()) return;
            registeredEffects.remove(effect.component);
        }
        if (!registered.containsKey(effect.component)) effect.component.detachPublicationQueue(this);
    }

    private void enqueueEffect(TrackedEffect effect) {
        if (effect.pending) return;
        effect.pending = true;
        pendingEffects.add(effect);
    }

    private void removeInput(UiComponentIdentity.Cell input, UiComponentFloatBinding binding) {
        var consumers = byInput.get(input);
        if (consumers == null) return;
        consumers.remove(binding);
        if (consumers.isEmpty()) byInput.remove(input);
    }

    private static boolean contains(UiComponentIdentity.Cell[] inputs, UiComponentIdentity.Cell input) {
        for (var candidate : inputs) if (candidate == input) return true;
        return false;
    }

    /** No user operators run during route collection. Keep shared edges in their original order.
     * A controlling boolean remains indexed while its branch is active; a switch is therefore
     * queued even if the new branch's leaves change before this boundary.
     */
    void refreshInputs(UiComponentFloatBinding binding) {
        if (!binding.publicationRouteDirty()) return;
        var previous = inputsByBinding.get(binding);
        if (previous == null) throw new IllegalStateException("Unregistered UI publication route");
        var next = binding.publicationInputs();
        for (var input : previous) if (!contains(next, input)) removeInput(input, binding);
        for (var input : next) {
            if (!contains(previous, input))
                byInput.computeIfAbsent(input, ignored -> new ArrayList<>(1)).add(binding);
        }
        inputsByBinding.put(binding, next);
        binding.clearPublicationRouteDirty();
    }

    boolean geometryInputsReady(UiComponentFloatBinding binding) {
        var inputs = inputsByBinding.get(binding);
        if (inputs == null) return false;
        return geometryInputsReady(inputs);
    }

    static boolean geometryInputsReady(UiComponentIdentity.Cell[] inputs) {
        for (var input : inputs)
            if (input.dependsOnGeometry() && !input.geometryReady()) return false;
        return true;
    }

    void enqueue(UiComponentFloatBinding binding) {
        if (binding.markPublicationPending()) pending.add(binding);
    }

    void invalidate(UiComponentIdentity.Cell input) {
        var effects = effectsByInput.get(input);
        if (effects != null) {
            for (int i = 0; i < effects.size(); i++) {
                var effect = effects.get(i);
                // A selector may change the active route even when its effective output is equal.
                if (input instanceof UiComponentIdentity.BooleanCell) effect.routeDirty = true;
                enqueueEffect(effect);
            }
        }
        var consumers = byInput.get(input);
        if (consumers == null) return;
        boolean selector = input instanceof UiComponentIdentity.BooleanCell;
        for (int i = 0; i < consumers.size(); i++) {
            var binding = consumers.get(i);
            // A conditional with a constant active branch can also have only one leaf.
            if (selector && !binding.isDirectSource(input)) binding.markPublicationRouteDirty();
            enqueue(binding);
        }
    }

    int drain(UiRuntime runtime) { return drain(runtime, false); }

    /** Effects share the document publication boundary and run before scalar/layout work.
     * Writes during setup/cleanup are coalesced for the next effect batch, never recursive.
     */
    private void drainEffects(UiRuntime runtime, long tree) {
        if (pendingEffects.isEmpty()) return;
        var oldBatch = effectBatch;
        effectBatch = pendingEffects;
        pendingEffects = oldBatch;
        draining = true;
        for (var effect : effectBatch) effect.pending = false;
        int cursor = 0;
        try {
            while (cursor < effectBatch.size()) {
                if (!runtime.canPublishComponentState() || runtime.treeRevision() != tree) break;
                var effect = effectBatch.get(cursor++);
                if (!effect.active() || effect.pending) continue;
                try {
                    // Update the active routes before evaluation, including when a newly selected
                    // program throws. Its inputs must still be able to schedule recovery.
                    refreshEffectInputs(effect);
                    if (!effect.sampleChanged()) continue;
                    // A failed setup may have closed the old activation. Do not retain its baseline.
                    effect.initialized = false;
                    effect.slot.runTracked(effect, effect.setup);
                    // A callback may write dependencies. Acknowledge only the pre-setup sample;
                    // the queued follow-up will observe the newer revisions.
                    effect.acceptSample();
                } catch (RuntimeException failure) {
                    // Failed evaluation retains the old activation; failed setup retries on a new write or rebind.
                    runtime.reportComponentPublicationFailure(failure);
                }
            }
        } finally {
            while (cursor < effectBatch.size()) {
                var effect = effectBatch.get(cursor++);
                if (effect.active()) enqueueEffect(effect);
            }
            effectBatch.clear();
            draining = false;
        }
    }

    /** A second, restricted publication phase, not another layout or scheduler pass. */
    int drainGeometryPaint(UiRuntime runtime) { return drain(runtime, true); }

    private int drain(UiRuntime runtime, boolean geometryPaintOnly) {
        if (draining) return 0;
        long tree = runtime.treeRevision();
        if (!geometryPaintOnly) {
            drainEffects(runtime, tree);
            if (!runtime.canPublishComponentState() || runtime.treeRevision() != tree) return 0;
        }
        // A post-layout phase must not take ownership of an unpublished tree revision.
        if (geometryPaintOnly && observedTreeRevision != tree) return 0;
        if (observedTreeRevision != tree) {
            // Cold reconciliation fence: retained bindings may need new native storage.
            for (var bindings : registered.values()) {
                for (int i = 0; i < bindings.size(); i++) enqueue(bindings.get(i));
            }
            observedTreeRevision = tree;
        }
        if (pending.isEmpty()) return 0;
        if (geometryPaintOnly) {
            // Retain the order and membership of general work. Only pure, typed geometry
            // paint may cross the layout boundary; no projection callbacks run here.
            int retained = 0;
            for (int i = 0; i < pending.size(); i++) {
                var binding = pending.get(i);
                if (binding.lateGeometryPaint()) batch.add(binding);
                else pending.set(retained++, binding);
            }
            while (pending.size() > retained) pending.removeLast();
            if (batch.isEmpty()) return 0;
        } else {
            var oldBatch = batch;
            batch = pending;
            pending = oldBatch;
        }
        draining = true;
        // Clear membership before any projection: invalidations during this batch belong
        // to the next boundary even when the target is still waiting in this batch.
        for (int i = 0; i < batch.size(); i++) batch.get(i).clearPublicationPending();
        int changed = 0, cursor = 0;
        try {
            while (cursor < batch.size()) {
                // A reentrant tree commit invalidates this batch's publication fence.
                if (!runtime.canPublishComponentState() || runtime.treeRevision() != tree) break;
                var binding = batch.get(cursor++);
                // An invalidation after batch capture belongs to the next boundary.
                if (!binding.isActive() || binding.publicationPending()) continue;
                try {
                    if (binding.publish()) changed++;
                } catch (RuntimeException failure) {
                    // A failed projection retries only on a related input or committed tree change.
                    runtime.reportComponentPublicationFailure(failure);
                }
            }
            return changed;
        } finally {
            // Strict error mode can abort the batch; preserve unvisited live work.
            while (cursor < batch.size()) {
                var binding = batch.get(cursor++);
                if (binding.isActive()) enqueue(binding);
            }
            batch.clear();
            draining = false;
        }
    }
}
