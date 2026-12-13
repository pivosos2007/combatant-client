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
import combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptContainers;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptObjectConverter;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

        Fixture() { this(tree("anchor")); }

        Fixture(UiNodeSpec spec) {
            runtime.setTree(spec);
            root = runtime.root();
            container = root.children().getFirst();
            outside = root.children().get(1);
            anchor = container.children().getFirst();
            root.setBounds(VIEWPORT);
            container.setBounds(new UiBounds(10, 10, 100, 100));
            anchor.setBounds(new UiBounds(20, 20, 40, 20));
            outside.setBounds(new UiBounds(120, 10, 50, 50));
            slot = UiAnchoredOverlay.mount(runtime, container.componentIdentities().getFirst());
        }

        @Override public void close() { runtime.releaseDocument(); }
    }

    private static Fixture portalFixture() {
        var children = tree("anchor").children();
        var f = new Fixture(node("root", UiStyle.DEFAULT, children.getFirst(),
                node("@component:6:Second:1:b:", UiStyle.DEFAULT), node("portal", UiStyle.builder().absolute(true).width(60).height(30).build())));
        f.root.children().getLast().state().setVisible(false);
        return f;
    }

    private static Map<String, Object> declaration() {
        return Map.ofEntries(Map.entry("mode", "modal"), Map.entry("side", "bottom"),
                Map.entry("alignment", "start"), Map.entry("width", 60), Map.entry("height", 30),
                Map.entry("gap", 4), Map.entry("viewportInset", 0), Map.entry("flip", true),
                Map.entry("minAnchorWidth", false), Map.entry("minWidth", 5), Map.entry("minHeight", 5),
                Map.entry("escape", true), Map.entry("outsidePrimary", true));
    }

    @Test void detachedAuthoringDeclarationAdmitsAndDismissesExactNativeOpening() {
        try (var f = portalFixture()) {
            var authored = new UiScriptObjectConverter().convert(Map.of("type", "panel",
                    "props", Map.of("opening", declaration())));
            var surface = f.root.children().getLast();
            var input = f.runtime.input();
            input.focus(f.anchor);
            var portal = UiScriptContainers.openPortal(f.slot, f.anchor, surface, authored.props().get("opening"));
            assertNotNull(portal);
            assertFalse(portal.presented());
            assertFalse(surface.isInputEligible(f.root));
            f.runtime.portalLayer().refresh(null);
            assertTrue(portal.presented());
            assertEquals(new UiBounds(20, 44, 60, 30), portal.placement().bounds());
            assertTrue(input.keyDown(f.root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
            assertTrue(portal.isClosed());
            assertFalse(surface.state().visible());
            assertSame(f.anchor, input.state().focusedNode());
            // Dismissal releases the exact lease; the caller must explicitly request a new opening.
            f.runtime.portalLayer().refresh(null);
            assertFalse(surface.state().visible());
            assertNotNull(UiScriptContainers.openPortal(f.slot, f.anchor, surface, authored.props().get("opening")));
        }
    }

    @Test void rejectedSurfaceAndForeignAnchorDoNotStrandSlot() {
        try (var f = portalFixture(); var foreign = portalFixture()) {
            var surface = f.root.children().getLast();
            assertNull(UiScriptContainers.openPortal(f.slot, foreign.anchor, surface, declaration()));
            assertNull(UiScriptContainers.openPortal(f.slot, f.anchor, foreign.root.children().getLast(), declaration()));
            assertNull(UiScriptContainers.openPortal(f.slot, f.anchor, f.outside, declaration()));
            var portal = UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration());
            assertNotNull(portal);
            assertNull(UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration()));
            assertFalse(portal.isClosed());
        }
    }

    @Test void competingOwnerCannotStealPortalAndMayRetryAfterRetirement() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var otherSlot = UiAnchoredOverlay.mount(f.runtime, f.outside.componentIdentities().getFirst());
            var first = UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration());
            assertNotNull(first);
            f.runtime.portalLayer().refresh(null);
            assertTrue(first.presented());
            assertNull(UiScriptContainers.openPortal(otherSlot, f.outside, surface, declaration()));
            assertTrue(first.presented());
            first.close();
            var second = UiScriptContainers.openPortal(otherSlot, f.outside, surface, declaration());
            assertNotNull(second);
            first.close();
            f.runtime.portalLayer().refresh(null);
            assertTrue(second.presented());
        }
    }

    @Test void malformedDeclarationsRejectBeforeAcquisition() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            for (var entry : Map.<String, Object>of("mode", "nested", "side", "diagonal",
                    "alignment", "unknown", "width", Double.MIN_VALUE, "height", Double.POSITIVE_INFINITY,
                    "gap", -1, "flip", "true", "minWidth", 0, "escape", 1).entrySet()) {
                var invalid = new HashMap<>(declaration());
                invalid.put(entry.getKey(), entry.getValue());
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptContainers.openPortal(f.slot, f.anchor, surface, invalid), entry.getKey());
            }
            var unknown = new HashMap<>(declaration());
            unknown.remove("mode");
            unknown.put("ownerId", 1);
            assertThrows(IllegalArgumentException.class,
                    () -> UiScriptContainers.openPortal(f.slot, f.anchor, surface, unknown));
            assertThrows(IllegalArgumentException.class,
                    () -> UiScriptContainers.openPortal(f.slot, f.anchor, surface, Map.of()));
            assertNotNull(UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration()));
        }
    }

    @Test void ownerRetirementClosesOpeningAndRejectsLateDeclaration() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var portal = UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration());
            assertNotNull(portal);
            f.runtime.portalLayer().refresh(null);
            assertTrue(portal.presented());
            f.container.componentIdentities().getFirst().owner().close();
            assertTrue(portal.isClosed());
            assertFalse(surface.state().visible());
            assertNull(UiScriptContainers.openPortal(f.slot, f.anchor, surface, declaration()));
        }
    }

    @Test void openingEdgeIsOneShotEvenAfterDismissalAndRetainedSurfaceReopening() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            assertFalse(surface.state().visible());
            var first = UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration());
            assertNotNull(first);
            f.runtime.portalLayer().refresh(null);
            assertTrue(first.presented());
            assertTrue(f.runtime.input().keyDown(f.root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
            assertTrue(first.isClosed());
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            assertFalse(surface.state().visible());
            var next = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(next);
            assertNotSame(edge, next);
            assertNotNull(UiScriptContainers.completePortal(f.slot, next, f.anchor, surface, declaration()));
        }
    }

    @Test void supersededForeignAndCancelledOpeningEdgesCannotStealNewerIntent() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var otherSlot = UiAnchoredOverlay.mount(f.runtime, f.outside.componentIdentities().getFirst());
            var old = f.slot.preparePortal(f.anchor, surface);
            var current = f.slot.preparePortal(f.anchor, surface);
            var foreign = otherSlot.preparePortal(f.outside, surface);
            assertNotNull(old);
            assertNotNull(current);
            assertNotNull(foreign);
            assertFalse(f.slot.cancelOpening(old));
            assertFalse(f.slot.cancelOpening(foreign));
            assertNull(UiScriptContainers.completePortal(f.slot, old, f.anchor, surface, declaration()));
            assertNull(UiScriptContainers.completePortal(f.slot, foreign, f.anchor, surface, declaration()));
            assertTrue(f.slot.cancelOpening(current));
            assertFalse(f.slot.cancelOpening(current));
            assertNull(UiScriptContainers.completePortal(f.slot, current, f.anchor, surface, declaration()));
            assertNotNull(UiScriptContainers.completePortal(otherSlot, foreign, f.outside, surface, declaration()));
        }
    }

    @Test void treeRevisionInvalidatesDelayedOpeningEvenWhenExactNodesSurvive() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            long revision = f.runtime.treeRevision();
            var children = tree("anchor").children();
            f.runtime.setTree(node("root", UiStyle.DEFAULT, children.getFirst(),
                    node("replacementOutside", UiStyle.DEFAULT),
                    node("portal", UiStyle.builder().absolute(true).width(60).height(30).build())));
            assertSame(f.root, f.runtime.root());
            assertSame(f.anchor, f.runtime.root().children().getFirst().children().getFirst());
            assertSame(surface, f.runtime.root().children().getLast());
            assertNotEquals(revision, f.runtime.treeRevision());
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            var next = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(next);
            assertNotNull(UiScriptContainers.completePortal(f.slot, next, f.anchor, surface, declaration()));
        }
    }

    @Test void interveningNativeAcquisitionInvalidatesPendingOpeningEvenAfterLeaseRetires() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            var lease = f.slot.open(f.anchor, POLICY);
            assertNotNull(lease);
            assertNull(f.slot.preparePortal(f.anchor, surface));
            lease.close();
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            assertFalse(surface.state().visible());
            assertNotNull(f.slot.preparePortal(f.anchor, surface));
        }
    }

    @Test void malformedAndRetargetedCompletionsConsumeOnlyTheirExactEdge() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            assertNull(f.slot.preparePortal(f.outside, surface));
            assertNull(f.slot.preparePortal(f.anchor, f.outside));
            var malformed = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(malformed);
            assertThrows(IllegalArgumentException.class,
                    () -> UiScriptContainers.completePortal(f.slot, malformed, f.anchor, surface, Map.of()));
            assertNull(UiScriptContainers.completePortal(f.slot, malformed, f.anchor, surface, declaration()));
            var retargeted = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(retargeted);
            assertNull(UiScriptContainers.completePortal(f.slot, retargeted, f.outside, surface, declaration()));
            assertNull(UiScriptContainers.completePortal(f.slot, retargeted, f.anchor, surface, declaration()));
            assertFalse(surface.state().visible());
        }
    }

    @Test void interveningFocusOwnershipChangeInvalidatesDelayedOpeningWithoutTreeChange() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            long revision = f.runtime.treeRevision();
            var input = f.runtime.input();
            long ownership = input.controlOwnershipEpoch();
            try (var scope = input.openFocusScope(f.outside.componentIdentities().getFirst().owner(), f.outside)) {
                assertFalse(scope.isClosed());
            }
            assertEquals(revision, f.runtime.treeRevision());
            assertNotEquals(ownership, input.controlOwnershipEpoch());
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            var next = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(next);
            assertNotNull(UiScriptContainers.completePortal(f.slot, next, f.anchor, surface, declaration()));
        }
    }

    @Test void inputAndOwnerRetirementRejectPendingOpeningEdges() {
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            f.runtime.releaseInput();
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            assertNull(f.slot.preparePortal(f.anchor, surface));
        }
        try (var f = portalFixture()) {
            var surface = f.root.children().getLast();
            var edge = f.slot.preparePortal(f.anchor, surface);
            assertNotNull(edge);
            f.container.componentIdentities().getFirst().owner().close();
            assertFalse(f.slot.cancelOpening(edge));
            assertNull(UiScriptContainers.completePortal(f.slot, edge, f.anchor, surface, declaration()));
            assertNull(f.slot.preparePortal(f.anchor, surface));
            assertFalse(surface.state().visible());
        }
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
