/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiPortalLayerTest {
    private static final UiOverlayPlacement.Policy POLICY = new UiOverlayPlacement.Policy(
            UiOverlayPlacement.Side.BOTTOM, UiOverlayPlacement.Alignment.START, 4, 0, true, false, 5, 5);
    private static final UiBounds VIEWPORT = new UiBounds(0, 0, 200, 150);

    private static UiNodeSpec panel(String key, UiStyle style, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.PANEL, UiProps.EMPTY, style, "", List.of(children));
    }

    private static UiNodeSpec tree(String anchor, String surface, boolean tail) {
        var owner = panel("@component:6:Editor:1:a:",
                UiStyle.builder().width(80).height(40).overflow(UiOverflow.HIDDEN).build(),
                panel(anchor, UiStyle.builder().width(40).height(20).build()));
        var content = new UiNodeSpec("button", UiNodeType.BUTTON, UiProps.EMPTY,
                UiStyle.builder().width(20).height(10).build(), "", Map.of("click", "test.button"), Map.of(), List.of());
        var portal = panel(surface, UiStyle.builder().absolute(true).width(60).height(30).build(), content);
        var outside = panel("outside", UiStyle.builder().width(40).height(20).build());
        return new UiNodeSpec("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                tail ? List.of(owner, outside, portal) : List.of(owner, portal, outside));
    }

    private static final class Fixture implements AutoCloseable {
        final UiRuntime runtime = new UiRuntime();
        final UiNode root, anchor, container, outside, surface, content;
        final UiAnchoredOverlay slot;
        final UiPortalLayer layer;

        Fixture() {
            runtime.setTree(tree("anchor", "portal", true));
            root = runtime.root();
            container = root.children().getFirst();
            anchor = container.children().getFirst();
            outside = root.children().get(1);
            surface = root.children().getLast();
            content = surface.children().getFirst();
            root.setBounds(VIEWPORT);
            container.setBounds(new UiBounds(10, 10, 80, 40));
            anchor.setBounds(new UiBounds(20, 20, 40, 20));
            outside.setBounds(new UiBounds(120, 10, 40, 20));
            surface.state().setVisible(false);
            slot = UiAnchoredOverlay.mount(runtime, container.componentIdentities().getFirst());
            layer = runtime.portalLayer();
        }

        UiPortalLayer.Portal open(UiPortalLayer.Mode mode) {
            return open(mode, UiPortalLayer.Dismissal.EXPLICIT);
        }

        UiPortalLayer.Portal open(UiPortalLayer.Mode mode, UiPortalLayer.Dismissal dismissal) {
            var lease = slot.open(anchor, POLICY);
            assertNotNull(lease);
            var portal = layer.open(lease, surface, mode, 60, 30, dismissal);
            assertNotNull(portal);
            return portal;
        }

        @Override public void close() { runtime.releaseDocument(); }
    }

    @Test void retainedTailSurfaceIsAssignedWithChildrenOutsideAnchorClip() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL);
            assertFalse(portal.presented());
            assertFalse(f.surface.isInputEligible(f.root));
            f.layer.refresh(null);
            assertTrue(portal.presented());
            assertEquals(new UiBounds(20, 44, 60, 30), f.surface.bounds());
            assertEquals(f.surface.bounds().x(), f.content.bounds().x());
            assertTrue(f.content.bounds().y() >= f.surface.bounds().y());
            assertSame(f.surface, f.content.parent());
            assertSame(f.root, f.surface.parent());
            assertSame(f.content, new UiHitTester().hitTest(f.root,
                    f.content.bounds().x() + 1, f.content.bounds().y() + 1).node());
        }
    }

    @Test void documentLayoutPublishesPendingPortalAndResizeUpdatesAllocation() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.runtime.layout(null, 0, 0, 200, 150);
            assertTrue(portal.presented());
            assertEquals(portal.placement().bounds(), f.surface.bounds());
            assertTrue(portal.resize(50, 25));
            f.layer.refresh(null);
            assertEquals(50f, f.surface.bounds().width());
            assertEquals(25f, f.surface.bounds().height());
            assertEquals(portal.placement().bounds(), f.surface.bounds());
        }
    }

    @Test void modalTrapBlocksOutsideFocusAndRestoresExactPriorNode() {
        try (var f = new Fixture()) {
            f.runtime.input().focus(f.anchor);
            assertSame(f.anchor, f.runtime.input().state().focusedNode());
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            assertTrue(portal.presented());
            f.runtime.input().focus(f.content);
            assertSame(f.content, f.runtime.input().state().focusedNode());
            f.runtime.input().focus(f.outside);
            assertSame(f.content, f.runtime.input().state().focusedNode());
            assertTrue(f.runtime.input().pointerDown(f.root, new UiPointerEvent(130, 15, 0)));
            assertTrue(f.runtime.input().pointerUp(f.root, new UiPointerEvent(130, 15, 0)));
            portal.close();
            assertFalse(f.surface.state().visible());
            assertSame(f.anchor, f.runtime.input().state().focusedNode());
        }
    }

    @Test void nonModalDoesNotTrapAndRetiredHandleCannotDismissReopening() {
        try (var f = new Fixture()) {
            var first = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            f.runtime.input().focus(f.outside);
            assertSame(f.outside, f.runtime.input().state().focusedNode());
            first.close();
            var second = f.open(UiPortalLayer.Mode.NON_MODAL);
            first.close();
            f.layer.refresh(null);
            assertTrue(second.presented());
            assertTrue(first.isClosed());
        }
    }

    @Test void nonModalCloseClearsCaptureBeforeReopeningSameSurface() {
        try (var f = new Fixture()) {
            var calls = new AtomicInteger();
            f.runtime.actions().register("test.button", ctx -> { calls.incrementAndGet(); return true; });
            var first = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            var input = f.runtime.input();
            var event = new UiPointerEvent(f.content.bounds().x() + 1, f.content.bounds().y() + 1, 0);
            assertTrue(input.pointerDown(f.root, event));
            assertSame(f.content, input.state().pressedNode());
            assertSame(f.content, input.state().focusedNode());
            first.close();
            assertNull(input.state().pressedNode());
            assertNull(input.state().focusedNode());
            assertNull(input.state().hoveredNode());
            assertFalse(f.content.state().active());
            assertFalse(f.content.state().focused());
            var second = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            assertTrue(second.presented());
            input.pointerUp(f.root, event);
            assertEquals(0, calls.get());
            assertTrue(input.pointerDown(f.root, event));
            assertTrue(input.pointerUp(f.root, event));
            assertEquals(1, calls.get());
        }
    }

    @Test void nonModalReopeningPrunesCaptureDeferredByProvisionalPublication() {
        try (var f = new Fixture()) {
            var calls = new AtomicInteger();
            f.runtime.actions().register("test.button", ctx -> { calls.incrementAndGet(); return true; });
            var first = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            var input = f.runtime.input();
            var event = new UiPointerEvent(f.content.bounds().x() + 1, f.content.bounds().y() + 1, 0);
            assertTrue(input.pointerDown(f.root, event));
            input.beginTreeUpdate();
            try {
                first.close();
                assertSame(f.content, input.state().pressedNode());
                assertFalse(f.surface.state().visible());
            } finally { input.endTreeUpdate(); }
            var second = f.open(UiPortalLayer.Mode.NON_MODAL);
            assertNull(input.state().pressedNode());
            assertNull(input.state().focusedNode());
            f.layer.refresh(null);
            assertTrue(second.presented());
            input.pointerUp(f.root, event);
            assertEquals(0, calls.get());
        }
    }

    @Test void nonModalClosePreservesOutsideFocus() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            var input = f.runtime.input();
            input.focus(f.outside);
            input.updateHover(f.root, f.content.bounds().x() + 1, f.content.bounds().y() + 1);
            assertSame(f.content, input.state().hoveredNode());
            portal.close();
            assertSame(f.outside, input.state().focusedNode());
            assertNull(input.state().hoveredNode());
            assertFalse(f.content.state().hovered());
        }
    }

    @Test void escapeCancelsLivePressBeforeDismissingModalAndRestoresFocus() {
        try (var f = new Fixture()) {
            var calls = new AtomicInteger();
            f.runtime.actions().register("test.button", ctx -> { calls.incrementAndGet(); return true; });
            var input = f.runtime.input();
            input.focus(f.anchor);
            var portal = f.open(UiPortalLayer.Mode.MODAL, new UiPortalLayer.Dismissal(true, false));
            f.layer.refresh(null);
            var press = new UiPointerEvent(f.content.bounds().x() + 1, f.content.bounds().y() + 1, 0);
            var escape = new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0);
            assertTrue(input.pointerDown(f.root, press));
            assertTrue(input.keyDown(f.root, escape));
            assertTrue(portal.presented());
            assertNull(input.state().pressedNode());
            input.pointerUp(f.root, press);
            assertEquals(0, calls.get());
            assertTrue(input.keyDown(f.root, escape));
            assertTrue(portal.isClosed());
            assertSame(f.anchor, input.state().focusedNode());
            assertFalse(input.keyDown(f.root, escape));
        }
    }

    @Test void outsidePrimaryConsumesBothEdgesAndDoesNotDismissInsidePress() {
        try (var f = new Fixture()) {
            var calls = new AtomicInteger();
            f.runtime.actions().register("test.button", ctx -> { calls.incrementAndGet(); return true; });
            var input = f.runtime.input();
            var policy = new UiPortalLayer.Dismissal(false, true);
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL, policy);
            f.layer.refresh(null);
            var inside = new UiPointerEvent(f.content.bounds().x() + 1, f.content.bounds().y() + 1, 0);
            assertTrue(input.pointerDown(f.root, inside));
            assertTrue(input.pointerUp(f.root, inside));
            assertEquals(1, calls.get());
            assertTrue(portal.presented());
            var outside = new UiPointerEvent(130, 15, 0);
            assertTrue(input.pointerDown(f.root, outside));
            assertTrue(portal.isClosed());
            assertNull(input.state().pressedNode());
            var reopened = f.open(UiPortalLayer.Mode.NON_MODAL, policy);
            f.layer.refresh(null);
            assertTrue(input.pointerUp(f.root, inside));
            assertTrue(reopened.presented());
            assertEquals(1, calls.get());
            assertTrue(input.pointerDown(f.root, inside));
            assertTrue(input.pointerUp(f.root, inside));
            assertEquals(2, calls.get());
        }
    }

    @Test void outsideDismissalConsumesEdgeWhenAnchorInvalidatesBeforeRefresh() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL, new UiPortalLayer.Dismissal(false, true));
            f.layer.refresh(null);
            f.anchor.state().setVisible(false);
            var outside = new UiPointerEvent(130, 15, 0);
            var input = f.runtime.input();
            assertTrue(input.pointerDown(f.root, outside));
            assertTrue(portal.isClosed());
            assertNull(input.state().pressedNode());
            assertTrue(input.pointerUp(f.root, outside));
        }
    }

    @Test void defaultPolicyDoesNotDismissModalOnEscapeOrOutsidePress() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            var input = f.runtime.input();
            assertFalse(input.keyDown(f.root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
            var outside = new UiPointerEvent(130, 15, 0);
            assertTrue(input.pointerDown(f.root, outside));
            assertTrue(input.pointerUp(f.root, outside));
            assertTrue(portal.presented());
        }
    }

    @Test void escapeDoesNotDismissNonModalPortalBehindIndependentFocusScope() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL, new UiPortalLayer.Dismissal(true, true));
            f.layer.refresh(null);
            var input = f.runtime.input();
            var owner = f.container.componentIdentities().getFirst().owner();
            try (var scope = input.openFocusScope(owner, f.container)) {
                assertFalse(input.keyDown(f.root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
                assertTrue(portal.presented());
                assertFalse(scope.isClosed());
            }
            assertTrue(input.keyDown(f.root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
            assertTrue(portal.isClosed());
        }
    }

    @Test void clippingDismissesModalInsteadOfTrappingOnInvisibleSurface() {
        try (var f = new Fixture()) {
            f.runtime.input().focus(f.anchor);
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            f.anchor.setBounds(new UiBounds(20, -40, 40, 20));
            f.layer.refresh(null);
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
            f.runtime.input().focus(f.outside);
            assertSame(f.outside, f.runtime.input().state().focusedNode());
        }
    }

    @Test void closingAnchorLeaseImmediatelyDismissesPortal() {
        try (var f = new Fixture()) {
            var anchor = f.slot.open(f.anchor, POLICY);
            var portal = f.layer.open(anchor, f.surface, UiPortalLayer.Mode.MODAL, 60, 30);
            f.layer.refresh(null);
            anchor.close();
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
            assertNull(portal.placement());
        }
    }

    @Test void treePublicationRevokesRemovedAnchorAndSurface() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            f.runtime.setTree(tree("replacement", "portal", true));
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
        }
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            f.runtime.setTree(tree("anchor", "replacementPortal", true));
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
            assertNotSame(f.surface, f.runtime.root().children().getLast());
        }
    }

    @Test void deniedPublicationDoesNotPrunePortalOrChangeModalFocus() {
        try (var f = new Fixture()) {
            var input = f.runtime.input();
            input.focus(f.anchor);
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            input.focus(f.content);
            assertTrue(portal.presented());
            assertSame(f.content, input.state().focusedNode());
            var placement = portal.placement();
            long revision = f.runtime.treeRevision();
            // Make the existing anchor temporarily ineligible, independently of the candidate.
            // A denied structural publication must not itself consume the opening.
            f.anchor.state().setVisible(false);
            var replacement = tree("replacement", "portal", true);
            assertFalse(f.runtime.trySetTree(replacement, () -> false));
            assertSame(f.root, f.runtime.root());
            assertSame(f.anchor, f.container.children().getFirst());
            assertTrue(input.hasCommittedRoot(f.root));
            assertEquals(revision, f.runtime.treeRevision());
            assertTrue(portal.presented());
            assertSame(placement, portal.placement());
            assertSame(f.content, input.state().focusedNode());
            // The ordinary portal boundary still validates live visibility. Restoring it before
            // that boundary allows the exact opening and its trap to survive the denied update.
            f.anchor.state().setVisible(true);
            f.layer.refresh(null);
            assertTrue(portal.presented());
            input.focus(f.outside);
            assertSame(f.content, input.state().focusedNode());
            assertTrue(f.runtime.trySetTree(replacement, () -> true));
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
        }
    }

    @Test void failedAdmissionDoesNotPruneButOrdinaryPortalBoundaryStillDoes() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.NON_MODAL);
            f.layer.refresh(null);
            assertTrue(portal.presented());
            f.anchor.state().setVisible(false);
            f.runtime.setErrorPolicy(UiErrorPolicy.THROW);
            long revision = f.runtime.treeRevision();
            var failure = new IllegalStateException("injected admission failure");
            assertSame(failure, assertThrows(IllegalStateException.class, () ->
                    f.runtime.trySetTree(tree("replacement", "portal", true), () -> { throw failure; })));
            assertEquals(revision, f.runtime.treeRevision());
            assertSame(f.anchor, f.container.children().getFirst());
            assertTrue(portal.presented());
            f.layer.prune();
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
        }
    }

    @Test void wrongSurfaceAndSecondOpeningAreRejectedWithoutStealingLease() {
        try (var f = new Fixture()) {
            var anchor = f.slot.open(f.anchor, POLICY);
            assertNull(f.layer.open(anchor, f.outside, UiPortalLayer.Mode.NON_MODAL, 60, 30));
            assertTrue(f.slot.refresh(anchor));
            f.surface.state().setVisible(true);
            assertNull(f.layer.open(anchor, f.surface, UiPortalLayer.Mode.NON_MODAL, 60, 30));
            f.surface.state().setVisible(false);
            var portal = f.layer.open(anchor, f.surface, UiPortalLayer.Mode.NON_MODAL, 60, 30);
            assertNotNull(portal);
            assertNull(f.layer.open(anchor, f.surface, UiPortalLayer.Mode.MODAL, 60, 30));
            f.runtime.setTree(tree("anchor", "portal", false));
            assertTrue(portal.isClosed());
        }
    }

    @Test void disjointExistingFocusTrapRejectsModalWithoutStealingIt() {
        try (var f = new Fixture()) {
            var owner = f.container.componentIdentities().getFirst().owner();
            try (var scope = f.runtime.input().openFocusScope(owner, f.container)) {
                var portal = f.open(UiPortalLayer.Mode.MODAL);
                f.layer.refresh(null);
                assertTrue(portal.isClosed());
                assertFalse(f.surface.state().visible());
                assertFalse(scope.isClosed());
                f.runtime.input().focus(f.anchor);
                f.runtime.input().focus(f.outside);
                assertSame(f.anchor, f.runtime.input().state().focusedNode());
            }
        }
    }

    @Test void inputTeardownClosesPortalAndAnchorWithoutReusingOldLayer() {
        try (var f = new Fixture()) {
            var portal = f.open(UiPortalLayer.Mode.MODAL);
            f.layer.refresh(null);
            f.runtime.releaseInput();
            assertTrue(portal.isClosed());
            assertFalse(f.surface.state().visible());
            assertNotSame(f.layer, f.runtime.portalLayer());
            assertNull(f.slot.open(f.anchor, POLICY));
        }
    }
}
