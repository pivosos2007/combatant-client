/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.text.TextRenderer;

import java.util.List;
import java.util.Objects;

/** Document-local portal admission and placement. The authored tree supplies a dedicated,
 * initially hidden, last absolute child of the root. This keeps rendering, hit testing,
 * reconciliation and mounted action identity on their existing paths. No node is reparented.
 * One live opening per document in this stage; nested modal admission is not implicit. */
public final class UiPortalLayer implements AutoCloseable {
    public enum Mode { NON_MODAL, MODAL }

    /** Input dismissal is opt-in. Outside-primary consumes the press and its release. */
    public record Dismissal(boolean escape, boolean outsidePrimary) {
        public static final Dismissal EXPLICIT = new Dismissal(false, false);
    }

    private final Thread thread = Thread.currentThread();
    private UiRuntime document;
    private UiLayoutEngine layout;
    private Portal active;
    private boolean changing;

    /** Constructed lazily by UiRuntime; open rejects any other instance. */
    public UiPortalLayer(UiRuntime document, UiLayoutEngine layout) {
        this.document = Objects.requireNonNull(document);
        this.layout = Objects.requireNonNull(layout);
    }

    /** A single opening, never reused. Closing a retired handle cannot affect a later opening. */
    public static final class Portal implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private UiPortalLayer layer;
        private UiAnchoredOverlay.Lease anchor;
        private UiNode root, surface;
        private List<UiComponentIdentity> identities;
        private final Mode mode;
        private final Dismissal dismissal;
        private float width, height;
        private UiInputDispatcher.FocusScope focus;
        private UiOverlayPlacement.Placement placement;

        private Portal(UiPortalLayer layer, UiAnchoredOverlay.Lease anchor, UiNode root, UiNode surface,
                       Mode mode, Dismissal dismissal, float width, float height) {
            this.layer = layer;
            this.anchor = anchor;
            this.root = root;
            this.surface = surface;
            this.identities = List.copyOf(surface.componentIdentities());
            this.mode = mode;
            this.dismissal = dismissal;
            this.width = width;
            this.height = height;
        }

        public boolean isClosed() { return layer == null; }
        public boolean presented() { return layer != null && placement != null && surface.state().visible(); }
        /** Last successfully presented geometry, not an authorization token. */
        public UiOverlayPlacement.Placement placement() { return presented() ? placement : null; }

        /** Desired border-box size; the next layout turn resolves placement and constraints. */
        public boolean resize(float width, float height) {
            checkThread();
            if (layer == null || layer.changing) return false;
            requireSize(width, height);
            this.width = width;
            this.height = height;
            return true;
        }

        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("Portal owner thread required");
        }

        @Override public void close() {
            checkThread();
            if (layer != null) layer.retire(this);
        }

        void anchorRetired() { close(); }
    }

    /** Admit the exact already-published surface. It stays hidden until the owner layout turn
     * has a valid placement and (for modal surfaces) an admitted focus scope. Caller owns
     * the authored surface lifecycle; no implicit node creation or visibility toggle at mount. */
    public Portal open(UiAnchoredOverlay.Lease anchor, UiNode surface, Mode mode, float width, float height) {
        return open(anchor, surface, mode, width, height, Dismissal.EXPLICIT);
    }

    /** The dismissal policy belongs to this opening, not to the retained surface or its next mount. */
    public Portal open(UiAnchoredOverlay.Lease anchor, UiNode surface, Mode mode, float width, float height,
                       Dismissal dismissal) {
        checkThread();
        Objects.requireNonNull(anchor);
        Objects.requireNonNull(surface);
        Objects.requireNonNull(mode);
        Objects.requireNonNull(dismissal);
        requireSize(width, height);
        if (document == null || active != null || changing || document.portalLayer() != this) return null;
        changing = true;
        try {
            var runtime = document;
            var root = runtime.root();
            if (surface.state().visible() || !structural(runtime, root, surface)) return null;
            // A close during provisional publication may have deferred input pruning.
            // Drain the hidden surface before its next opening can make old captures eligible.
            runtime.input().pruneInactive();
            if (document != runtime || active != null || surface.state().visible()
                    || !structural(runtime, root, surface) || !anchor.refreshPortal(runtime)
                    || document != runtime || active != null
                    || surface.state().visible() || !structural(runtime, root, surface)) return null;
            var portal = new Portal(this, anchor, root, surface, mode, dismissal, width, height);
            if (!anchor.attachPortal(portal)) return null;
            active = portal;
            runtime.input().attachPortalLayer(this);
            return portal;
        } finally { changing = false; }
    }

    boolean dismissEscape(UiNode root) {
        return dismiss(root, false, 0, 0);
    }

    boolean dismissOutsidePrimary(UiNode root, float x, float y) {
        return dismiss(root, true, x, y);
    }

    private boolean dismiss(UiNode root, boolean outside, float x, float y) {
        checkThread();
        var portal = active;
        if (changing || portal == null || portal.root != root || !portal.presented()
                || !(outside ? portal.dismissal.outsidePrimary() : portal.dismissal.escape())) return false;
        if (outside && (!Float.isFinite(x) || !Float.isFinite(y)
                || UiOverlayPlacement.contains(portal.surface.bounds(), x, y))) return false;
        changing = true;
        try {
            // A qualifying input edge must not reach the background if validation retires its opening.
            if (!current(portal)) { retire(portal); return true; }
            if (!portal.presented() || !document.input().allowsPortalDismissal(root, portal.surface)
                    || outside && UiOverlayPlacement.contains(portal.surface.bounds(), x, y)) return false;
            retire(portal);
            return true;
        } finally { changing = false; }
    }

    /** Called after committed tree publication, even before a new layout pass. */
    public void prune() {
        checkThread();
        if (changing || active == null) return;
        changing = true;
        try {
            var portal = active;
            if (!current(portal)) retire(portal);
        } finally { changing = false; }
    }

    /** Called only by the document after ordinary layout/scroll assignment. An unplaceable
     * opening is dismissed rather than leaving an invisible modal trap. */
    public void refresh(TextRenderer fallback) {
        checkThread();
        if (changing || active == null) return;
        changing = true;
        var portal = active;
        try {
            if (!current(portal)) { retire(portal); return; }
            var runtime = document;
            var surface = portal.surface;
            var placement = portal.anchor.samplePortal(runtime, portal.root.bounds(), portal.width, portal.height);
            if (placement == null || !current(portal)) { retire(portal); return; }
            if (!placement.bounds().equals(surface.bounds()) || surface.assignmentDirty() || surface.measureDirty()) {
                layout.layoutPortalSurface(surface, fallback, placement.bounds());
            }
            if (!current(portal) || !placement.bounds().equals(surface.bounds())) { retire(portal); return; }
            surface.state().setVisible(true);
            if (portal.mode == Mode.MODAL && portal.focus == null) {
                var scope = portal.anchor.portalOwner(runtime);
                if (scope == null) { retire(portal); return; }
                // The existing focus manager owns the trap and restores the exact former focus.
                // A synchronous focus callback may retire the anchor; close an orphan immediately.
                UiInputDispatcher.FocusScope acquired;
                try {
                    acquired = runtime.input().openFocusScope(scope, surface);
                } catch (IllegalArgumentException rejected) {
                    // A physically disjoint existing modal scope is not a valid nested trap.
                    // Hide before pruning; even a partially installed trap must be revoked.
                    retire(portal);
                    runtime.input().pruneInactive();
                    return;
                } catch (IllegalStateException rejected) {
                    // An input callback may ask for layout before the dispatcher is idle.
                    // Defer this opening without leaving an interactive untrapped modal.
                    if (active == portal && surface.componentIdentities().equals(portal.identities)) {
                        surface.state().setVisible(false);
                    }
                    runtime.input().pruneInactive();
                    if (!current(portal)) retire(portal);
                    return;
                }
                if (active != portal || acquired.isClosed()) {
                    acquired.close();
                    retire(portal);
                    return;
                }
                portal.focus = acquired;
            }
            if (!current(portal) || !surface.isInputEligible(portal.root) || !current(portal)) {
                retire(portal);
                return;
            }
            portal.placement = placement;
        } catch (RuntimeException | Error failure) {
            retire(portal);
            throw failure;
        } finally { changing = false; }
    }

    private boolean current(Portal portal) {
        var runtime = document;
        if (runtime == null || portal == null || active != portal || portal.layer != this) return false;
        var root = portal.root;
        var surface = portal.surface;
        var anchor = portal.anchor;
        var identities = portal.identities;
        return structural(runtime, root, surface) && surface.componentIdentities().equals(identities)
                && (portal.focus == null || !portal.focus.isClosed())
                && (portal.placement == null || surface.state().visible())
                && anchor.refreshPortal(runtime) && active == portal && document == runtime
                && structural(runtime, root, surface) && surface.componentIdentities().equals(identities)
                && (portal.focus == null || !portal.focus.isClosed());
    }

    private static boolean structural(UiRuntime runtime, UiNode root, UiNode surface) {
        // Tail order is the existing paint/hit-test order. Do not mount into a scrolling
        // or virtual root; such a root needs an explicit non-scrolling document wrapper.
        if (root == null || runtime.root() != root || !runtime.input().hasCommittedRoot(root)
                || root == surface || surface.parent() != root || root.children().isEmpty()
                || root.children().getLast() != surface || !surface.style().absolute()
                || UiScrollRuntime.scrollsX(root) || UiScrollRuntime.scrollsY(root)
                || root.state().existingVirtualViewport() != null || surface.state().disabled()) return false;
        return true;
    }

    private void retire(Portal portal) {
        if (active != portal || portal == null) return;
        boolean prior = changing;
        changing = true;
        try {
            active = null;
            var runtime = document;
            if (runtime != null) runtime.input().detachPortalLayer(this);
            var surface = portal.surface;
            var anchor = portal.anchor;
            var focus = portal.focus;
            var identities = portal.identities;
            portal.layer = null;
            portal.root = portal.surface = null;
            portal.anchor = null;
            portal.identities = null;
            portal.focus = null;
            portal.placement = null;
            // Do not change visibility on a semantically replaced retained node.
            if (surface.componentIdentities().equals(identities)) surface.state().setVisible(false);
            anchor.detachPortal(portal);
            try { anchor.close(); }
            finally {
                if (focus != null) focus.close();
                else if (runtime != null) runtime.input().pruneInactive();
            }
        } finally { changing = prior; }
    }

    private static void requireSize(float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height) || width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid portal preferred size");
        }
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Portal layer owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (document != null) document.input().detachPortalLayer(this);
        document = null;
        layout = null;
        if (active != null) retire(active);
    }
}
