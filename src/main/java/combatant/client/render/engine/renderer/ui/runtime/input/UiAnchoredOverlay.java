/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;
import combatant.client.runtime.OwnerScope;

import java.util.List;
import java.util.Objects;

/** One owner-local anchor slot, mounted once for a retained component lifetime. A portal owner
 * samples the lease after layout and consumes its detached placement constraints. This class
 * neither publishes a tree nor moves a retained node out of normal layout. */
public final class UiAnchoredOverlay implements AutoCloseable {
    private final Thread thread = Thread.currentThread();
    private UiRuntime runtime;
    private UiComponentIdentity component;
    private OwnerScope owner;
    private Lease active;
    private boolean checking;

    private UiAnchoredOverlay(UiRuntime runtime, UiComponentIdentity component, OwnerScope owner) {
        this.runtime = runtime;
        this.component = component;
        this.owner = owner;
    }

    public static UiAnchoredOverlay mount(UiRuntime runtime, UiComponentIdentity component) {
        Objects.requireNonNull(runtime);
        Objects.requireNonNull(component);
        var owner = component.owner();
        return owner.own(new UiAnchoredOverlay(runtime, component, owner));
    }

    /** Exact open identity. Retired leases retain no document, anchor, policy or owner. */
    public static final class Lease implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private UiAnchoredOverlay slot;
        private UiNode root, anchor;
        private List<UiComponentIdentity> identities;
        private UiOverlayPlacement.Policy policy;
        private final boolean point;
        private final float localX, localY;
        private UiBounds lastVisible, lastViewport;
        private float lastWidth, lastHeight;
        private UiOverlayPlacement.Placement lastPlacement;
        private UiPortalLayer.Portal portal;

        private Lease(UiAnchoredOverlay slot, UiNode root, UiNode anchor, UiOverlayPlacement.Policy policy,
                      boolean point, float localX, float localY) {
            this.slot = slot;
            this.root = root;
            this.anchor = anchor;
            this.identities = List.copyOf(anchor.componentIdentities());
            this.policy = policy;
            this.point = point;
            this.localX = localX;
            this.localY = localY;
        }

        public boolean isClosed() { return slot == null; }

        @Override public void close() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("Overlay lease owner thread required");
            if (slot != null) slot.retire(this);
        }

        OwnerScope portalOwner(UiRuntime runtime) {
            return slot != null && slot.runtime == runtime && slot.active == this ? slot.owner : null;
        }

        boolean refreshPortal(UiRuntime runtime) {
            return portalOwner(runtime) != null && slot.refresh(this);
        }

        UiOverlayPlacement.Placement samplePortal(UiRuntime runtime, UiBounds viewport, float width, float height) {
            return portalOwner(runtime) == null ? null : slot.sample(this, viewport, width, height);
        }

        boolean attachPortal(UiPortalLayer.Portal next) {
            if (slot == null || portal != null) return false;
            portal = Objects.requireNonNull(next);
            return true;
        }

        void detachPortal(UiPortalLayer.Portal expected) {
            if (portal == expected) portal = null;
        }

        private void retire() {
            var retiredPortal = portal;
            portal = null;
            slot = null;
            root = anchor = null;
            identities = null;
            policy = null;
            clearPlacement();
            if (retiredPortal != null) retiredPortal.anchorRetired();
        }

        private void clearPlacement() {
            lastVisible = lastViewport = null;
            lastPlacement = null;
        }
    }

    public Lease open(UiNode anchor, UiOverlayPlacement.Policy policy) {
        return open(anchor, policy, false, 0, 0);
    }

    /** A context-menu point is local to the exact retained anchor, so it follows its layout. */
    public Lease openAt(UiNode anchor, float localX, float localY, UiOverlayPlacement.Policy policy) {
        if (!Float.isFinite(localX) || !Float.isFinite(localY) || localX < 0 || localY < 0) {
            throw new IllegalArgumentException("Invalid local overlay anchor point");
        }
        return open(anchor, policy, true, localX, localY);
    }

    private Lease open(UiNode anchor, UiOverlayPlacement.Policy policy, boolean point, float x, float y) {
        checkThread();
        Objects.requireNonNull(anchor);
        Objects.requireNonNull(policy);
        if (checking || active != null || runtime == null) return null;
        var document = runtime;
        var scope = owner;
        var identity = component;
        UiNode root = document.root();
        checking = true;
        try {
            if (!scope.isActive() || !currentDocument(document, root) || !anchor.isInputEligible(root)
                    || !currentTreePath(anchor, root, identity) || !currentDocument(document, root)
                    || owner != scope || component != identity || scope.isClosed() || !identity.isMounted()) return null;
            active = new Lease(this, root, anchor, policy, point, x, y);
            return active;
        } finally { checking = false; }
    }

    /** Revalidate membership independently of placement; a fully clipped anchor remains mounted. */
    public boolean refresh(Lease lease) {
        checkThread();
        if (checking || lease == null || active != lease || runtime == null) return false;
        checking = true;
        try { return validate(lease); }
        finally { checking = false; }
    }

    /** Owner-turn geometry. Null means no visible placement (or a retired lease); no stale
     * result is returned after removal, owner retirement, clipping or geometry changes. */
    public UiOverlayPlacement.Placement sample(Lease lease, UiBounds viewport, float width, float height) {
        checkThread();
        if (checking || lease == null || active != lease || runtime == null) return null;
        checking = true;
        try {
            if (!validate(lease)) return null;
            UiBounds visible = visibleAnchor(lease.anchor, lease.root, viewport);
            if (visible != null && lease.point) {
                double x = (double) lease.anchor.bounds().x() + lease.localX;
                double y = (double) lease.anchor.bounds().y() + lease.localY;
                if (!UiOverlayPlacement.contains(visible, (float) x, (float) y)) visible = null;
                else visible = new UiBounds((float) x, (float) y, 0, 0);
            }
            if (visible == null) {
                lease.clearPlacement();
                return null;
            }
            if (visible.equals(lease.lastVisible) && Objects.equals(viewport, lease.lastViewport)
                    && Float.compare(width, lease.lastWidth) == 0 && Float.compare(height, lease.lastHeight) == 0) {
                return lease.lastPlacement;
            }
            var placement = lease.point
                    ? UiOverlayPlacement.placePoint(visible.x(), visible.y(), viewport, width, height, lease.policy)
                    : UiOverlayPlacement.place(visible, viewport, width, height, lease.policy);
            lease.lastVisible = visible;
            lease.lastViewport = viewport;
            lease.lastWidth = width;
            lease.lastHeight = height;
            lease.lastPlacement = placement;
            return placement;
        } finally { checking = false; }
    }

    private boolean validate(Lease lease) {
        var document = runtime;
        var scope = owner;
        var identity = component;
        var anchor = lease.anchor;
        var root = lease.root;
        var identities = lease.identities;
        boolean valid = scope.isActive() && active == lease && currentDocument(document, root)
                && anchor.isInputEligible(root) && currentTreePath(anchor, root, identity)
                && anchor.componentIdentities().equals(identities)
                && active == lease && owner == scope && component == identity && !scope.isClosed()
                && identity.isMounted() && currentDocument(document, root);
        if (!valid) retire(lease);
        return valid;
    }

    private static boolean currentDocument(UiRuntime document, UiNode root) {
        return root != null && document.root() == root && document.input().hasCommittedRoot(root);
    }

    /** Callback-free membership recheck after eligibility predicates, which can publish a tree. */
    private static boolean currentTreePath(UiNode anchor, UiNode root, UiComponentIdentity identity) {
        boolean inside = false;
        for (UiNode node = anchor; node != null; ) {
            if (!node.state().visible() || node.state().disabled()) return false;
            for (var mounted : node.componentIdentities()) {
                if (!mounted.isMounted()) return false;
                inside |= mounted == identity;
            }
            if (node == root) return inside;
            var parent = node.parent();
            if (parent == null || !parent.children().contains(node)) return false;
            node = parent;
        }
        return false;
    }

    /** Conservative rectangular visibility, shared logical bounds, no visual-shape hit testing. */
    private static UiBounds visibleAnchor(UiNode anchor, UiNode root, UiBounds viewport) {
        var visible = UiOverlayPlacement.intersection(anchor.bounds(), viewport);
        for (UiNode node = anchor.parent(); visible != null && node != null; node = node.parent()) {
            if (node == root || node.type() == UiNodeType.SCROLL || node.style().overflow().clips()) {
                visible = UiOverlayPlacement.intersection(visible, node.bounds());
            }
            if (node == root) break;
        }
        return visible;
    }

    private void retire(Lease lease) {
        if (active == lease) {
            active = null;
            lease.retire();
        }
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Overlay owner thread required");
    }

    @Override public void close() {
        checkThread();
        if (active != null) retire(active);
        runtime = null;
        component = null;
        owner = null;
    }
}
