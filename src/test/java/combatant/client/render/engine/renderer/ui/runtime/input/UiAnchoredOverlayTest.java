/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiAnchoredOverlayTest {
    private static final UiBounds VIEWPORT = new UiBounds(0, 0, 200, 150);
    private static final UiOverlayPlacement.Policy POLICY = new UiOverlayPlacement.Policy(
            UiOverlayPlacement.Side.BOTTOM, UiOverlayPlacement.Alignment.START, 4, 0, true, false, 5, 5);

    private static UiNodeSpec node(String key, UiStyle style, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, style, "", List.of(children));
    }

    private static UiNodeSpec tree(String anchor) {
        return node("root", UiStyle.DEFAULT,
                node("@component:6:Editor:1:a:", UiStyle.builder().overflow(UiOverflow.HIDDEN).build(), node(anchor, UiStyle.DEFAULT)),
                node("outside", UiStyle.DEFAULT));
    }

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final UiNode root, container, anchor, outside;
        final UiAnchoredOverlay slot;

        Fixture() {
            runtime.setTree(tree("anchor"));
            root = runtime.root();
            container = root.children().getFirst();
            outside = root.children().getLast();
            anchor = container.children().getFirst();
            root.setBounds(VIEWPORT);
            container.setBounds(new UiBounds(10, 10, 100, 100));
            anchor.setBounds(new UiBounds(20, 20, 40, 20));
            outside.setBounds(new UiBounds(120, 10, 50, 50));
            slot = UiAnchoredOverlay.mount(runtime, container.componentIdentities().getFirst());
        }

        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void exactAnchorSlotCachesPlacementAndFollowsRetainedMovement() {
        try (var f = new Fixture()) {
            assertNull(f.slot.open(f.outside, POLICY));
            var lease = f.slot.open(f.anchor, POLICY);
            assertNotNull(lease);
            assertNull(f.slot.open(f.anchor, POLICY));
            var first = f.slot.sample(lease, VIEWPORT, 60, 30);
            assertEquals(new UiBounds(20, 44, 60, 30), first.bounds());
            assertSame(first, f.slot.sample(lease, VIEWPORT, 60, 30));
            f.anchor.setBounds(new UiBounds(30, 40, 40, 20));
            assertEquals(new UiBounds(30, 64, 60, 30), f.slot.sample(lease, VIEWPORT, 60, 30).bounds());
        }
    }

    @Test void clippingHidesPlacementWithoutRetiringMountedAnchor() {
        try (var f = new Fixture()) {
            var lease = f.slot.open(f.anchor, POLICY);
            f.anchor.setBounds(new UiBounds(20, 0, 40, 20));
            assertEquals(new UiBounds(20, 24, 60, 30), f.slot.sample(lease, VIEWPORT, 60, 30).bounds());
            f.anchor.setBounds(new UiBounds(20, -40, 40, 20));
            assertNull(f.slot.sample(lease, VIEWPORT, 60, 30));
            assertTrue(f.slot.refresh(lease));
            f.anchor.setBounds(new UiBounds(20, 30, 40, 20));
            assertNotNull(f.slot.sample(lease, VIEWPORT, 60, 30));
        }
    }

    @Test void oldLeaseCloseCannotDismissReopenedSlot() {
        try (var f = new Fixture()) {
            var previous = f.slot.open(f.anchor, POLICY);
            previous.close();
            var current = f.slot.open(f.anchor, POLICY);
            assertNotNull(current);
            previous.close();
            assertFalse(current.isClosed());
            assertNull(f.slot.sample(previous, VIEWPORT, 60, 30));
            assertTrue(f.slot.refresh(current));
        }
    }

    @Test void removedAnchorDoesNotRetargetAndOwnerReleaseClosesOpenLease() {
        try (var f = new Fixture()) {
            var previous = f.slot.open(f.anchor, POLICY);
            f.runtime.setTree(tree("replacement"));
            assertFalse(f.slot.refresh(previous));
            assertTrue(previous.isClosed());
            var replacement = f.runtime.root().children().getFirst().children().getFirst();
            var current = f.slot.open(replacement, POLICY);
            assertNotNull(current);
            f.runtime.releaseDocument();
            assertTrue(current.isClosed());
            assertFalse(f.slot.refresh(current));
        }
    }

    @Test void pointAnchorTracksLocalPositionAndClipsOnScroll() {
        try (var f = new Fixture()) {
            var lease = f.slot.openAt(f.anchor, 10, 5, POLICY);
            assertEquals(new UiBounds(30, 29, 60, 30), f.slot.sample(lease, VIEWPORT, 60, 30).bounds());
            f.anchor.setBounds(new UiBounds(30, 0, 40, 20));
            assertNull(f.slot.sample(lease, VIEWPORT, 60, 30));
            f.anchor.setBounds(new UiBounds(30, 30, 40, 20));
            assertEquals(new UiBounds(40, 39, 60, 30), f.slot.sample(lease, VIEWPORT, 60, 30).bounds());
        }
    }

    @Test void disabledAnchorAndInputRetirementRevokeLease() {
        try (var f = new Fixture()) {
            var previous = f.slot.open(f.anchor, POLICY);
            f.anchor.state().setDisabled(true);
            assertNull(f.slot.sample(previous, VIEWPORT, 60, 30));
            assertTrue(previous.isClosed());
            f.anchor.state().setDisabled(false);
            var current = f.slot.open(f.anchor, POLICY);
            f.runtime.releaseInput();
            assertFalse(f.slot.refresh(current));
            assertTrue(current.isClosed());
        }
    }
}
