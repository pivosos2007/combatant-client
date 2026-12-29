/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleResolver;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

import java.util.ArrayList;

/** Owner-only binding. Only immutable Window tickets and detached projected props may reach the lane. */
final class UiVirtualWindowBinding {
    private static final int MAX_OWNER_DEPTH = 256;
    private final UiRuntime runtime;
    private final UiNode owner;
    private final UiVirtualViewport viewport;
    private final UiNode[] path;
    private final UiStyleResolver styles;
    private float overscan;
    private boolean released;

    UiVirtualWindowBinding(UiRuntime runtime, UiNode owner, float overscan) {
        this.runtime = runtime;
        this.owner = owner;
        this.viewport = owner.state().existingVirtualViewport();
        setOverscan(overscan);
        if (viewport == null || viewport.generation() == 0 || owner.type() != UiNodeType.SCROLL
                || !validOwnerStyle(owner.style())) {
            throw new IllegalArgumentException("Virtual binding requires a published, clipped single-axis scroll owner");
        }
        var ancestors = new ArrayList<UiNode>();
        for (UiNode node = owner; node != null; node = node.parent()) {
            if (ancestors.size() == MAX_OWNER_DEPTH) throw new IllegalArgumentException("Virtual owner path too deep");
            ancestors.add(node);
            if (node == runtime.root()) break;
            UiNode parent = node.parent();
            if (parent == null || node.key().isBlank()) throw new IllegalArgumentException("Virtual owner requires a stable keyed path");
            int matches = 0;
            for (UiNode sibling : parent.children()) {
                if (sibling.siblingKey().equals(node.siblingKey())) matches++;
            }
            if (matches != 1 || !parent.children().contains(node)) {
                throw new IllegalArgumentException("Ambiguous or retired virtual owner path");
            }
        }
        if (ancestors.getLast() != runtime.root()) throw new IllegalArgumentException("Foreign virtual owner");
        path = new UiNode[ancestors.size()];
        for (int i = 0; i < path.length; i++) path[i] = ancestors.get(path.length - i - 1);
        styles = new UiStyleResolver(runtime.styleCache());
    }

    UiVirtualViewport viewport() { return viewport; }

    boolean isLive() { return livePath() && validOwnerStyle(owner.style()); }

    boolean owns(UiNode node) {
        return !released && node == owner && owner.state().existingVirtualViewport() == viewport;
    }

    void setOverscan(float value) {
        if (!Float.isFinite(value) || value < 0.0f) throw new IllegalArgumentException("Invalid virtual overscan");
        overscan = value;
    }

    UiVirtualViewport.Window sample() {
        if (!isLive()) throw new IllegalStateException("Virtual owner retired or changed axis");
        return runtime.requestVirtualWindow(owner, overscan);
    }

    /** Verify the exact same keyed path, owner geometry contract and ordered detached row roots. */
    boolean accepts(UiVirtualViewport.Window ticket, UiNodeSpec root) {
        if (ticket == null || !livePath() || root == null) return false;
        UiNodeSpec candidate = root;
        for (int i = 0; i < path.length; i++) {
            if (!candidate.isDetachedSnapshot() || !path[i].sameIdentity(candidate)) return false;
            if (i + 1 == path.length) break;
            UiNode next = path[i + 1];
            UiNodeSpec match = null;
            for (UiNodeSpec child : candidate.children()) {
                if (child.key().isBlank() || !next.siblingKey().equals(UiComponentIdentity.siblingKey(child.key()))) continue;
                if (match != null) return false;
                match = child;
            }
            if (match == null) return false;
            candidate = match;
        }
        if (!runtime.acceptsVirtualWindow(owner, ticket, candidate.children(), overscan)) return false;
        if (!validOwnerStyle(styles.resolve(candidate))) return false;
        var siblings = new ObjectOpenHashSet<String>();
        for (UiNodeSpec child : candidate.children()) {
            if (!child.isDetachedSnapshot() || !siblings.add(UiComponentIdentity.siblingKey(child.key()))) return false;
            UiStyle style = styles.resolve(child);
            if (style.absolute() || style.marginLeft() != 0.0f || style.marginRight() != 0.0f
                    || style.marginTop() != 0.0f || style.marginBottom() != 0.0f
                    || !viewport.acceptsNaturalItemStyle(style)) return false;
        }
        return true;
    }

    /** Publish the validated worker result and any pending index in the same owner transaction. */
    void publish(UiVirtualViewport.Window ticket, UiNodeSpec root) {
        if (!accepts(ticket, root)) throw new IllegalArgumentException("Virtual result does not match the live requested window");
        runtime.setVirtualTree(owner, ticket, root, overscan);
    }

    /** The lease check runs inside the existing native transaction before its index is published. */
    boolean tryPublish(UiVirtualViewport.Window ticket, UiNodeSpec root, java.util.function.BooleanSupplier admission) {
        if (!accepts(ticket, root)) throw new IllegalArgumentException("Virtual result does not match the live requested window");
        return runtime.trySetVirtualTree(owner, ticket, root, overscan, admission);
    }

    /**
     * Validates the exact detached window and publishes its owner-projected native candidate
     * in the existing virtual index transaction. Projection changes only surface properties,
     * not the detached row keys or virtual geometry contract. The runtime validates the
     * actual reconciled rows again before publishing the index.
     *
     * @param ticket current requested window
     * @param root exact detached worker root
     * @param surface owner projection of that root, or null for a plain detached candidate
     * @param admission read-only candidate veto, including any surface input policies
     * @param transfer optional terminal scalar receipt transfer; null for an ordinary commit
     * @return true on native commit; false on admission denial
     * @throws IllegalArgumentException if the window or projection is not current
     */
    boolean tryPublishCandidate(UiVirtualViewport.Window ticket, UiNodeSpec root,
            UiScriptSurfaceTree.Prepared surface, java.util.function.Predicate<UiNode> admission,
            java.util.function.Predicate<UiNode> transfer) {
        if (!accepts(ticket, root)) throw new IllegalArgumentException("Virtual result does not match the live requested window");
        var retainedRoot = surface == null ? root : surface.rootFor(root);
        return transfer == null
                ? runtime.trySetVirtualTreeCandidate(owner, ticket, retainedRoot, overscan, admission)
                : runtime.trySetVirtualTreeWithPreparedScalars(owner, ticket, retainedRoot, overscan, admission, transfer);
    }

    /** Deterministically rejected current source candidates can be released without touching the live index. */
    boolean reject(UiVirtualViewport.Window ticket) {
        return ticket != null && owns(owner) && viewport.cancelReplacement(ticket);
    }

    private boolean livePath() {
        if (!owns(owner) || runtime.root() != path[0]) return false;
        for (int i = 1; i < path.length; i++) {
            if (path[i].parent() != path[i - 1] || !path[i - 1].children().contains(path[i])) return false;
        }
        return true;
    }

    private boolean validOwnerStyle(UiStyle style) {
        return style.clip() && style.overflow() == (viewport.horizontal() ? UiOverflow.SCROLL_X : UiOverflow.SCROLL_Y);
    }

    void release() {
        if (released) return;
        released = true;
        if (owner.state().existingVirtualViewport() == viewport) owner.state().clearVirtualViewport();
    }
}
