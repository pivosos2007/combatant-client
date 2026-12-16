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
        component.detachPublicationQueue(this);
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

    /** A second, restricted publication phase, not another layout or scheduler pass. */
    int drainGeometryPaint(UiRuntime runtime) { return drain(runtime, true); }

    private int drain(UiRuntime runtime, boolean geometryPaintOnly) {
        if (draining) return 0;
        long tree = runtime.treeRevision();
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
