/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStyleLayoutDependency;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;

/**
 * Reconciles a retained UI node tree with a new specification.
 * Reusable nodes retain their state; replaced and removed subtrees receive unmount callbacks.
 */
// TODO: Implement component-aware state preservation and scoped invalidation, including stale focus/capture/action references after removal.
public final class UiReconciler {
    private final UiNodeMatcher matcher = new UiNodeMatcher();
    private UiDiffStats lastStats = new UiDiffStats();

    private Transaction active;

    public UiNode reconcile(UiNode current, UiNodeSpec spec) {
        return reconcile(current, spec, new UiReconcileContext(null));
    }

    /** Lifecycle notifications are delivered after commit. Callback failures are reported, not rolled back. */
    public UiNode reconcile(UiNode current, UiNodeSpec spec, UiReconcileContext context) {
        try (Transaction transaction = begin(current, spec, context)) {
            UiNode result = transaction.root();
            transaction.commit();
            return result;
        }
    }

    public Transaction begin(UiNode current, UiNodeSpec spec) {
        return begin(current, spec, new UiReconcileContext(null));
    }

    /**
     * Opens an owner-thread transaction. Until commit or close, touched nodes are provisional
     * and must not be rendered, dispatched to input or mutated by other consumers.
     */
    public Transaction begin(UiNode current, UiNodeSpec spec, UiReconcileContext context) {
        if (active != null) throw new IllegalStateException("UI reconciliation is already active");
        Transaction transaction = new Transaction(context);
        active = transaction;
        try {
            transaction.root = reconcileNode(current, spec, transaction);
            return transaction;
        } catch (RuntimeException | Error failure) {
            transaction.close();
            throw failure;
        }
    }

    private enum EventKind { MOUNT, UPDATE, UNMOUNT }
    private record LifecycleEvent(EventKind kind, UiNode node) { }
    private record ComponentChange(UiNode node, int retained, boolean newRoot) { }

    public final class Transaction implements AutoCloseable {
        private final UiReconcileContext context;
        private final UiDiffStats stats = new UiDiffStats();
        private final ArrayList<UiNode.ReconcileState> journal = new ArrayList<>();
        private final ArrayList<LifecycleEvent> events;
        private ArrayList<UiNode> retiredRoots;
        private ArrayList<UiNode> retiredMotionNodes;
        private ArrayList<ComponentChange> retiredComponents;
        private ArrayList<ComponentChange> provisionalComponents;
        private ArrayList<UiNode> layoutDirtyNodes;
        private UiNode root;
        private boolean scalarFallbackChanged;
        private boolean finished;

        private Transaction(UiReconcileContext context) {
            this.context = java.util.Objects.requireNonNull(context);
            events = context.hasLifecycle() ? new ArrayList<>() : null;
        }

        public UiNode root() { return root; }
        public boolean topologyChanged() { return stats.topologyChanged(); }
        public boolean layoutChanged() { return stats.layoutChanged(); }
        public boolean renderProgramChanged() { return stats.renderProgramChanged(); }
        public boolean scalarFallbackChanged() { return scalarFallbackChanged; }

        /** Proves transfer of the exact scalar owner through the active reconciliation journal.
         * A retained outer component may survive a changed semantic suffix; its retired inner
         * neighbours may not borrow that permission. A retired ancestor cannot transfer children. */
        public boolean retainsScalarTarget(UiNode predecessor, UiNode candidate, long ownerId) {
            if (finished || active != this || predecessor == null || candidate == null) return false;
            var identities = predecessor.componentIdentities();
            int count = UiComponentIdentity.sharedPrefix(identities, candidate.componentIdentities());
            boolean ownerRetained = false;
            for (int i = 0; i < count; i++) {
                var identity = identities.get(i);
                if (identity.instanceId() == ownerId && identity.isMounted()) {
                    ownerRetained = true;
                    break;
                }
            }
            if (!ownerRetained) return false;
            if (predecessor == candidate) return true;
            if (retiredComponents == null || provisionalComponents == null) return false;
            boolean retired = false;
            for (var change : retiredComponents) {
                if (change.node() == predecessor && change.retained() == count) {
                    retired = true;
                    break;
                }
            }
            if (!retired) return false;
            for (var change : provisionalComponents) {
                if (change.node() == candidate && change.newRoot() && change.retained() == count) return true;
            }
            return false;
        }

        /** Journal a retained target even if normal reconciliation skipped its snapshot.
         * Rollback restores the exact prop storage; successful commit invalidates layout
         * only for a destination actually consumed by measurement.
         */
        public void stageScalarFallback(UiNode node, String property, float value) {
            if (finished || active != this) throw new IllegalStateException("UI reconciliation transaction is closed");
            // Caller verified target membership and the typed destination.
            journal.add(node.captureReconcileState());
            if (!node.stageRetiredScalarFallback(property, value)) return;
            scalarFallbackChanged = true;
            if (UiPropLayoutDependency.affectsLayout(node.type(), property)) {
                stats.noteLayoutInputsChanged();
                invalidateLayoutOnCommit(node);
            }
        }

        private void event(EventKind kind, UiNode node) {
            if (events != null) events.add(new LifecycleEvent(kind, node));
        }

        private void retire(UiNode node) { retire(node, 0); }

        private void retire(UiNode node, int retained) {
            if (node.parent() != null) {
                if (retiredRoots == null) retiredRoots = new ArrayList<>();
                retiredRoots.add(node);
            }
            unmountSubtree(node, retained, this);
        }

        private void retireMotion(UiNode node) {
            if (retiredMotionNodes == null) retiredMotionNodes = new ArrayList<>();
            retiredMotionNodes.add(node);
        }

        private void retireComponents(UiNode node, int retained) {
            if (node.componentIdentities().isEmpty()) return;
            if (retiredComponents == null) retiredComponents = new ArrayList<>();
            retiredComponents.add(new ComponentChange(node, retained, false));
        }

        private void mountComponents(UiNode node, int retained, boolean newRoot) {
            if (node.componentIdentities().isEmpty()) return;
            if (provisionalComponents == null) provisionalComponents = new ArrayList<>();
            provisionalComponents.add(new ComponentChange(node, retained, newRoot));
        }

        private int publishComponents(UiEnvironment documentEnvironment) {
            // Every retired capability must be inactive before any resource cleanup runs.
            if (retiredComponents != null) {
                for (ComponentChange change : retiredComponents) change.node().invalidateComponentIdentities(change.retained());
            }
            if (provisionalComponents != null) {
                for (ComponentChange change : provisionalComponents) change.node().publishComponentIdentities(change.retained());
                provisionalComponents.clear();
            }
            int environmentEffects = root != null && topologyChanged()
                    ? root.refreshEnvironmentTree(documentEnvironment, true) : 0;
            // The new identities and environment must be visible before any retirement
            // callback. A recoverable motion cleanup failure cannot abort this commit.
            retireMotionAfterCommit();
            if (retiredComponents != null) {
                for (ComponentChange change : retiredComponents) change.node().disposeComponentIdentities(change.retained());
                retiredComponents.clear();
            }
            return environmentEffects;
        }

        private void retireMotionAfterCommit() {
            if (retiredMotionNodes == null) return;
            try {
                for (UiNode node : retiredMotionNodes) {
                    try {
                        node.state().retireMotion();
                    } catch (RuntimeException failure) {
                        FailureBoundary.requireRecoverable(failure);
                        DebugLog.error("UI motion disposal failed: " + node.runtimeId(), failure);
                    }
                }
            } finally {
                retiredMotionNodes.clear();
            }
        }

        private void invalidateLayoutOnCommit(UiNode node) {
            if (layoutDirtyNodes == null) layoutDirtyNodes = new ArrayList<>();
            layoutDirtyNodes.add(node);
        }

        public void commit() { commit(UiEnvironment.EMPTY); }

        /** Publishes inherited environment after mount, before retirement or lifecycle callbacks. */
        public int commit(UiEnvironment documentEnvironment) {
            java.util.Objects.requireNonNull(documentEnvironment);
            if (finished) throw new IllegalStateException("UI reconciliation transaction is closed");
            finished = true;
            context.publishStats(stats);
            lastStats = stats;
            journal.clear();
            if (layoutDirtyNodes != null) {
                for (UiNode node : layoutDirtyNodes) node.invalidateLayout();
                layoutDirtyNodes.clear();
            }
            if (retiredRoots != null) {
                for (UiNode node : retiredRoots) node.setParent(null);
                retiredRoots.clear();
            }
            try {
                int environmentEffects = publishComponents(documentEnvironment);
                if (events != null) {
                    for (LifecycleEvent event : events) {
                        try {
                            switch (event.kind()) {
                                case MOUNT -> context.lifecycle().onMount(event.node());
                                case UPDATE -> context.lifecycle().onUpdate(event.node());
                                case UNMOUNT -> context.lifecycle().onUnmount(event.node());
                            }
                        } catch (RuntimeException failure) {
                            FailureBoundary.requireRecoverable(failure);
                            DebugLog.error("UI lifecycle callback failed: " + event.kind(), failure);
                        }
                    }
                }
                return environmentEffects;
            } finally {
                if (events != null) events.clear();
                active = null;
            }
        }

        @Override public void close() {
            if (finished) return;
            for (int i = journal.size() - 1; i >= 0; i--) journal.get(i).restore();
            journal.clear();
            if (retiredRoots != null) retiredRoots.clear();
            if (retiredMotionNodes != null) retiredMotionNodes.clear();
            if (retiredComponents != null) retiredComponents.clear();
            if (provisionalComponents != null) {
                for (ComponentChange change : provisionalComponents) {
                    if (!change.newRoot()) continue;
                    change.node().invalidateComponentIdentities(change.retained());
                    change.node().disposeComponentIdentities(change.retained());
                }
                provisionalComponents.clear();
            }
            if (layoutDirtyNodes != null) layoutDirtyNodes.clear();
            if (events != null) events.clear();
            finished = true;
            active = null;
        }
    }

    private UiNode reconcileNode(UiNode current, UiNodeSpec spec, Transaction transaction) {
        if (spec == null) {
            if (current != null) transaction.retire(current);
            return null;
        }
        if (current != null && current.hasAppliedSnapshot(spec)) {
            transaction.stats.noteSkippedSubtree();
            return current;
        }

        UiNode node;
        if (matcher.canReuse(current, spec)) {
            node = current;
            if (!node.componentIdentities().isEmpty() && !node.componentIdentities().get(0).isMounted()) {
                transaction.mountComponents(node, 0, false);
            }
            transaction.journal.add(node.captureReconcileState());
            var previousStyle = node.style();
            var previousProps = node.props();
            boolean detached = node.hasDetachedAppliedSnapshot() && spec.isDetachedSnapshot();
            node.updateFromSpecProvisional(spec);
            // Legacy mutable authored values cannot be a reliable comparison baseline.
            if (!detached || UiStyleLayoutDependency.requiresLayout(node.type(), previousStyle, node.style())
                    || UiPropLayoutDependency.requiresLayoutForReplacement(node.type(), previousProps, node.props())) {
                transaction.stats.noteLayoutInputsChanged();
                transaction.invalidateLayoutOnCommit(node);
            }
            // UiRenderProgram bakes clip/marquee flags and sibling layer order into its tape.
            if ((previousStyle.clip() || previousStyle.marquee()) != (node.style().clip() || node.style().marquee())
                    || previousStyle.layer() != node.style().layer()
                    || previousStyle.zIndex() != node.style().zIndex()) {
                transaction.stats.noteRenderFlagsChanged();
            }
            transaction.stats.noteReused();
            transaction.event(EventKind.UPDATE, node);
        } else {
            node = UiNode.create(spec, current);
            int retained = current == null ? 0 : UiComponentIdentity.sharedPrefix(
                    current.componentIdentities(), node.componentIdentities());
            if (current != null) {
                transaction.stats.noteReplaced();
                transaction.retire(current, retained);
            }
            transaction.mountComponents(node, retained, true);
            transaction.stats.noteMounted();
            transaction.event(EventKind.MOUNT, node);
        }

        var nextChildren = reconcileChildren(node == current ? current : null, spec, transaction);
        if (!node.children().equals(nextChildren)) {
            // A pure keyed reorder is structural even when every child was retained.
            if (node == current) {
                transaction.stats.noteChangedChildList();
                transaction.invalidateLayoutOnCommit(node);
            }
            node.replaceChildrenProvisional(nextChildren);
        }
        node.markAppliedSnapshot(spec);
        return node;
    }

    public UiDiffStats lastStats() {
        return lastStats;
    }

    private List<UiNode> reconcileChildren(UiNode previousParent,
                                           UiNodeSpec parentSpec,
                                           Transaction transaction) {
        List<UiNodeSpec> childSpecs = parentSpec.children();
        if (childSpecs.isEmpty() && (previousParent == null || previousParent.children().isEmpty())) {
            return List.of();
        }
        List<UiNode> previousChildren = previousParent != null ? previousParent.children() : List.of();
        Object2ObjectOpenHashMap<String, UiNode> keyed = null;
        for (int i = 0, n = previousChildren.size(); i < n; i++) {
            UiNode child = previousChildren.get(i);
            if (!child.key().isBlank()) {
                if (keyed == null) keyed = new Object2ObjectOpenHashMap<>(n);
                keyed.put(child.siblingKey(), child);
            }
        }

        ObjectOpenHashSet<String> semanticKeys = null;
        ObjectOpenHashSet<UiNode> used = previousChildren.isEmpty() ? null : new ObjectOpenHashSet<>(childSpecs.size());
        ObjectArrayList<UiNode> next = new ObjectArrayList<>(childSpecs.size());
        for (int i = 0; i < childSpecs.size(); i++) {
            UiNodeSpec childSpec = childSpecs.get(i);
            UiNode candidate = null;
            if (!childSpec.key().isBlank()) {
                String siblingKey = UiComponentIdentity.siblingKey(childSpec.key());
                if (UiComponentIdentity.isSemanticKey(childSpec.key())) {
                    if (semanticKeys == null) semanticKeys = new ObjectOpenHashSet<>();
                    if (!semanticKeys.add(siblingKey)) {
                        throw new IllegalArgumentException("Duplicate semantic UI component key: " + siblingKey + " under " + parentSpec.key());
                    }
                }
                if (keyed != null) candidate = keyed.get(siblingKey);
            } else if (i < previousChildren.size() && previousChildren.get(i).key().isBlank()) {
                candidate = previousChildren.get(i);
            }

            if (candidate != null && !used.add(candidate)) candidate = null;
            UiNode child = reconcileNode(candidate, childSpec, transaction);
            if (child != null) next.add(child);
        }

        if (used != null) {
            for (int i = 0, n = previousChildren.size(); i < n; i++) {
                UiNode oldChild = previousChildren.get(i);
                if (!used.contains(oldChild)) {
                    transaction.retire(oldChild);
                }
            }
            used.clear();
        }
        if (keyed != null) keyed.clear();
        next.trim();
        return next;
    }

    private void unmountSubtree(UiNode node, int retained, Transaction transaction) {
        if (node == null) return;
        for (UiNode child : node.children()) {
            unmountSubtree(child, 0, transaction);
        }
        transaction.retireMotion(node);
        transaction.retireComponents(node, retained);
        transaction.stats.noteUnmounted();
        transaction.event(EventKind.UNMOUNT, node);
    }
}
