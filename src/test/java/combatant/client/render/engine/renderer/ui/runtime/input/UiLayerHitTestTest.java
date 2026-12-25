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
import combatant.client.render.engine.renderer.ui.runtime.style.UiLayerClip;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiLayerHitTestTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, UiProps props, UiNodeSpec... children) {
        return new UiNodeSpec(key, type, props, style, "", List.of(children));
    }

    private static UiNode sized(UiNode node, float x, float y, float width, float height) {
        node.setBounds(new UiBounds(x, y, width, height));
        return node;
    }

    private static UiNode root(UiNodeSpec... children) {
        UiNodeSpec root = new UiNodeSpec("root", UiNodeType.ROOT, UiProps.of("interactive", false),
                UiStyle.DEFAULT, "", List.of(children));
        return sized(UiNode.fromSpec(root), 0, 0, 200, 200);
    }

    @Test
    void transformedLayerHitUsesInverseGeometryAndReturnsLocalCoordinates() {
        UiStyle style = UiStyle.builder().layer(true)
                .translateX(20).translateY(5).scale(0.5f).build();
        UiNode root = root(spec("card", UiNodeType.PANEL, style, UiProps.of("interactive", true)));
        UiNode card = root.children().getFirst();
        sized(card, 10, 10, 100, 40);
        root.setBounds(new UiBounds(0, 0, 200, 200));
        UiHitTester tester = new UiHitTester();

        // Local (12, 48) maps through center origin (60,30), scale .5, translate (20,5) to (56,44).
        UiHitResult hit = tester.hitTest(root, 56f, 44f);
        assertTrue(hit.hit());
        assertSame(card, hit.node());
        assertEquals(2f, hit.localX(), 0.001f);
        assertEquals(38f, hit.localY(), 0.001f);

        // An original-space point outside the transformed rectangle must miss the layer.
        assertFalse(tester.hitTest(root, 12f, 48f).hit());
        assertFalse(tester.hitTest(root, 120f, 30f).hit());
    }

    @Test
    void zIndexControlsFrontHitOrderIndependentlyOfTreeOrder() {
        UiStyle front = UiStyle.builder().layer(true).zIndex(2).build();
        UiStyle back = UiStyle.builder().layer(true).zIndex(1).build();
        UiNode root = root(
                spec("front", UiNodeType.PANEL, front, UiProps.of("interactive", true)),
                spec("back", UiNodeType.PANEL, back, UiProps.of("interactive", true)));
        UiNode frontNode = root.children().get(0), backNode = root.children().get(1);
        sized(frontNode, 0, 0, 50, 50);
        sized(backNode, 0, 0, 50, 50);
        UiHitTester tester = new UiHitTester();
        UiHitResult hit = tester.hitTest(root, 25f, 25f);
        assertSame(frontNode, hit.node(), "higher z-index layer must win shared overlaps");
        assertEquals(25f, hit.localX());
        assertEquals(25f, hit.localY());

        // Swap authored z-order: tree order still lists front first, but back now owns the hit.
        UiStyle reorderedFront = UiStyle.builder().layer(true).zIndex(-1).build();
        UiNode reordered = root(
                spec("front", UiNodeType.PANEL, reorderedFront, UiProps.of("interactive", true)),
                spec("back", UiNodeType.PANEL, back, UiProps.of("interactive", true)));
        UiNode reorderedFrontNode = reordered.children().get(0), reorderedBackNode = reordered.children().get(1);
        sized(reorderedFrontNode, 0, 0, 50, 50);
        sized(reorderedBackNode, 0, 0, 50, 50);
        assertSame(reorderedBackNode, tester.hitTest(reordered, 25f, 25f).node());
    }

    @Test
    void roundedLayerClipRejectsCornerHitsAndTransformKeepsClipAligned() {
        UiStyle style = UiStyle.builder().layer(true).radius(20).layerClip(UiLayerClip.ROUNDED).build();
        UiNode root = root(spec("card", UiNodeType.PANEL, style, UiProps.of("interactive", true)));
        UiNode card = root.children().getFirst();
        sized(card, 0, 0, 100, 100);
        UiHitTester tester = new UiHitTester();
        assertSame(card, tester.hitTest(root, 50f, 50f).node());
        assertSame(card, tester.hitTest(root, 1f, 50f).node(), "straight side has no corner cutout");
        assertTrue(tester.hitTest(root, 2f, 2f).node() == null, "rounded corner cutout must miss");
        assertTrue(tester.hitTest(root, 1f, 10f).node() == null, "rounded corner arc must miss");

        UiStyle scaled = UiStyle.builder().layer(true).radius(20).layerClip(UiLayerClip.ROUNDED)
                .translateX(20).scale(0.5f).build();
        UiNode scaledRoot = root(spec("card", UiNodeType.PANEL, scaled, UiProps.of("interactive", true)));
        UiNode scaledCard = scaledRoot.children().getFirst();
        sized(scaledCard, 0, 0, 100, 100);
        // Origin center (50,50), scale .5, translate 20 -> transformed bounds (20,0? y=25) 50x50.
        assertSame(scaledCard, tester.hitTest(scaledRoot, 45f, 50f).node());
        assertTrue(tester.hitTest(scaledRoot, 46f, 26f).node() == null, "scaled corner cutout must miss");
    }

    @Test
    void disabledTransformedLayerKeepsCursorHitAndNormalMiss() {
        UiStyle style = UiStyle.builder().layer(true).translateX(30).build();
        UiNode root = root(spec("card", UiNodeType.PANEL, style,
                new UiProps(java.util.Map.of("interactive", true, "disabled", true))));
        UiNode card = root.children().getFirst();
        sized(card, 0, 0, 50, 50);
        UiHitTester tester = new UiHitTester();
        assertFalse(tester.hitTest(root, 60f, 20f).hit());
        UiHitResult cursor = tester.cursorHitTest(root, 60f, 20f);
        assertSame(card, cursor.node());
        assertEquals(30f, cursor.localX());
    }
}
