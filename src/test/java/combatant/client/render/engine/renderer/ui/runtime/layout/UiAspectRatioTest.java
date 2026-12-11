/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexBasis;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiAspectRatioTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec leaf(String key, float w, float h, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", w, "intrinsicHeight", h));
    }

    private static UiNodeSpec box(String key, UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return node(key, type, style, Map.of(), children);
    }

    private static UiNode mount(UiNodeSpec spec) { return new UiReconciler().reconcile(null, spec); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode node, int i) { return node.children().get(i); }
    private static UiStyle ratio(float value) { return UiStyle.builder().aspectRatio(value).build(); }
    private static void dimensions(UiNode node, float w, float h) {
        assertEquals(w, node.bounds().width(), 0.0001f);
        assertEquals(h, node.bounds().height(), 0.0001f);
    }

    @Test void validationAndStyleCopy() {
        assertThrows(IllegalArgumentException.class, () -> ratio(-1));
        assertThrows(IllegalArgumentException.class, () -> ratio(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> ratio(Float.POSITIVE_INFINITY));
        assertEquals(2f, UiStyle.builder(ratio(2)).opacity(0.5f).build().aspectRatio());
        assertEquals(0f, UiStyle.builder(ratio(2)).aspectRatio(0).build().aspectRatio());
        assertEquals(0, Float.floatToRawIntBits(ratio(-0.0f).aspectRatio()));
        assertEquals(0f, UiStyle.DEFAULT.aspectRatio());
    }

    @Test void intrinsicRatioIsBorderBoxAndFitsFiniteLimits() {
        var root = mount(leaf("root", 10, 30, UiStyle.builder(ratio(2)).padding(5).build()));
        var engine = engine();
        engine.layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        dimensions(root, 80, 40);
        engine.layout(root, null, 0, 0, 50, 50);
        dimensions(root, 50, 25);
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 30);
        dimensions(root, 60, 30);
        engine.layout(root, null, 0, 0, 0, 80);
        dimensions(root, 0, 0);
    }

    @Test void explicitDimensionsAndBoundsOverridePreferredRatio() {
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT,
                leaf("a", 8, 8, UiStyle.builder(ratio(2)).width(60).height(50).build()),
                leaf("b", 8, 8, UiStyle.builder(ratio(2)).width(60).minHeight(40).build()),
                leaf("c", 8, 8, UiStyle.builder(ratio(2)).height(40).maxWidth(50).build()),
                leaf("d", 8, 8, UiStyle.builder(ratio(2)).width(0).build())));
        engine().layout(root, null, 0, 0, 100, 100);
        dimensions(child(root, 0), 60, 50);
        dimensions(child(root, 1), 60, 40);
        dimensions(child(root, 2), 50, 40);
        dimensions(child(root, 3), 0, 0);
    }

    @Test void relativeDriverMakesDerivedAxisDefiniteForDescendants() {
        var inner = box("inner", UiNodeType.STACK,
                UiStyle.builder(ratio(2)).relativeSizing(UiRelativeSizing.size(0.5f, UiRelativeSizing.UNSET)).padding(5).build(),
                leaf("percent", 5, 5, UiStyle.builder().relativeSizing(UiRelativeSizing.size(0.5f, 0.5f)).build()));
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT, inner));
        var engine = engine();
        engine.layout(root, null, 0, 0, 200, 200);
        dimensions(child(root, 0), 100, 50);
        dimensions(child(child(root, 0), 0), 45, 20);
        engine.layout(root, null, 0, 0, 120, 100);
        dimensions(child(root, 0), 60, 30);
        dimensions(child(child(root, 0), 0), 25, 10);
    }

    @Test void ratioFollowsFinalMainAllocationRatherThanBasis() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().align(UiAlign.CENTER).build(),
                leaf("a", 20, 10, UiStyle.builder(ratio(2)).grow(1).build()),
                leaf("b", 20, 10, UiStyle.builder(ratio(2)).grow(1).maxWidth(30).build())));
        engine().layout(root, null, 0, 0, 100, 60);
        assertEquals(new UiBounds(0, 12.5f, 70, 35), child(root, 0).bounds());
        assertEquals(new UiBounds(70, 22.5f, 30, 15), child(root, 1).bounds());
        assertEquals(20f, child(root, 0).measuredWidth());
        assertEquals(35f, root.state().contentHeight());
    }

    @Test void columnShrinkDerivesCrossAndExplicitCrossIsNotOverwritten() {
        var root = mount(box("root", UiNodeType.COLUMN, UiStyle.builder().align(UiAlign.STRETCH).build(),
                leaf("a", 80, 80, UiStyle.builder(ratio(2)).flexBasis(UiFlexBasis.logical(80)).shrink(1).build()),
                leaf("b", 80, 80, UiStyle.builder(ratio(2)).width(30).flexBasis(UiFlexBasis.logical(80)).shrink(1).build())));
        engine().layout(root, null, 0, 0, 120, 100);
        dimensions(child(root, 0), 100, 50);
        dimensions(child(root, 1), 30, 50);
        assertEquals(50f, child(root, 1).bounds().y());
    }

    @Test void definiteMainCanMeasureAutoCrossFromFinalFlexWithoutFeedback() {
        for (var type : new UiNodeType[]{UiNodeType.ROW, UiNodeType.COLUMN}) {
            boolean row = type == UiNodeType.ROW;
            var root = mount(box("root", type, UiStyle.DEFAULT,
                    leaf("a", 20, 10, UiStyle.builder(ratio(2)).grow(1).build())));
            var engine = engine();
            engine.layout(root, null, 0, 0, row ? 100 : UiLayoutProposal.UNBOUNDED, row ? UiLayoutProposal.UNBOUNDED : 50);
            dimensions(root, 100, 50);
            dimensions(child(root, 0), 100, 50);
            engine.layout(root, null, 0, 0, row ? 100 : UiLayoutProposal.UNBOUNDED, row ? UiLayoutProposal.UNBOUNDED : 50);
            assertEquals(0, engine.measuredNodes());
            assertEquals(0, engine.assignedNodes());
        }
    }

    @Test void scrollCrossExtentReflectsFinalRatioAndTranslationIsMeasureFree() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(),
                leaf("a", 20, 10, UiStyle.builder(ratio(2)).grow(1).build())));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 20);
        dimensions(child(root, 0), 100, 50);
        assertEquals(50f, root.state().contentHeight());
        root.state().setCurrentScroll(0, 15);
        root.invalidateAssignment();
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(-15f, child(root, 0).bounds().y());
        assertEquals(0, engine.measuredNodes());
        engine.layout(root, null, 0, 0, 60, 20);
        assertEquals(30f, root.state().contentHeight());
    }

    @Test void absoluteAnchorsAndVectorViewportRespectRatioAndIndependentDrivers() {
        var root = mount(box("root", UiNodeType.VECTOR, UiStyle.DEFAULT,
                leaf("a", 10, 10, ratio(2)),
                leaf("b", 10, 10, UiStyle.builder(ratio(2)).absolute(true).offsetX(10).offsetRight(10).offsetBottom(5).build()),
                leaf("c", 10, 10, UiStyle.builder(ratio(2)).absolute(true).offsetX(10).offsetRight(10).offsetY(5).offsetBottom(5).build())));
        engine().layout(root, null, 0, 0, 100, 80);
        dimensions(child(root, 0), 100, 50);
        assertEquals(new UiBounds(10, 35, 80, 40), child(root, 1).bounds());
        assertEquals(new UiBounds(10, 5, 80, 70), child(root, 2).bounds());
    }

    @Test void intrinsicSoftCapDoesNotTurnRelativeDescendantDefinite() {
        var inner = box("inner", UiNodeType.STACK, UiStyle.builder(ratio(2)).maxWidth(80).build(),
                leaf("a", 80, 40, UiStyle.builder().relativeSizing(UiRelativeSizing.size(0.5f, 0.5f)).build()));
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT, inner));
        engine().layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        dimensions(child(root, 0), 80, 40);
        dimensions(child(child(root, 0), 0), 80, 40);
    }

    @Test void ratioReplacingStretchDoesNotInventDefinitenessOnIntrinsicMainAxis() {
        var inner = box("inner", UiNodeType.STACK, ratio(2),
                leaf("a", 40, 20, UiStyle.builder().relativeSizing(UiRelativeSizing.size(0.5f, 0.5f)).build()));
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().align(UiAlign.STRETCH).build(), inner));
        var engine = engine();
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 80);
        dimensions(child(root, 0), 40, 20);
        dimensions(child(child(root, 0), 0), 40, 20);
        engine.layout(root, null, 0, 0, 40, 80);
        dimensions(child(root, 0), 40, 20);
        dimensions(child(child(root, 0), 0), 20, 10);
    }

    @Test void ratioChangeInvalidatesLayoutButPaintChangeDoesNot() {
        var reconcile = new UiReconciler();
        var engine = engine();
        UiNode root = reconcile.reconcile(null, leaf("root", 20, 10, ratio(2)));
        engine.layout(root, null, 0, 0, 100, 100);
        dimensions(root, 100, 50);
        root = reconcile.reconcile(root, leaf("root", 20, 10, ratio(4)));
        engine.layout(root, null, 0, 0, 100, 100);
        dimensions(root, 100, 25);
        assertTrue(engine.measuredNodes() > 0);
        root = reconcile.reconcile(root, leaf("root", 20, 10, UiStyle.builder(ratio(4)).opacity(0.5f).build()));
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void warmAndColdNestedRatioLayoutsAgreeAcrossResizes() {
        Random random = new Random(0x3900);
        for (int i = 0; i < 80; i++) {
            var a = leaf("a", 15 + random.nextInt(40), 10, UiStyle.builder(ratio(1 + random.nextInt(4))).grow(1).shrink(1).build());
            var b = leaf("b", 25, 20, UiStyle.builder(ratio(1 + random.nextInt(4))).flexBasis(UiFlexBasis.fraction(0.25f)).grow(1).shrink(1).build());
            var inner = box("inner", i % 2 == 0 ? UiNodeType.ROW : UiNodeType.COLUMN,
                    UiStyle.builder().grow(1).shrink(1).padding(2).build(), a, b);
            var spec = box("root", UiNodeType.ROW, UiStyle.builder().align(UiAlign.STRETCH).build(), inner,
                    leaf("right", 10, 10, UiStyle.builder(ratio(2)).flexBasis(UiFlexBasis.logical(20)).build()));
            var warm = mount(spec);
            var engine = engine();
            for (int j = 0; j < 5; j++) {
                float w = 40 + random.nextInt(160), h = 20 + random.nextInt(100);
                engine.layout(warm, null, 0, 0, w, h);
                var cold = mount(spec);
                engine().layout(cold, null, 0, 0, w, h);
                assertGeometry(cold, warm);
                engine.layout(warm, null, 0, 0, w, h);
                assertEquals(0, engine.measuredNodes());
                assertEquals(0, engine.assignedNodes());
            }
        }
    }

    private static void assertGeometry(UiNode expected, UiNode actual) {
        assertEquals(expected.bounds(), actual.bounds());
        assertEquals(expected.measuredWidth(), actual.measuredWidth());
        assertEquals(expected.measuredHeight(), actual.measuredHeight());
        assertEquals(expected.state().contentWidth(), actual.state().contentWidth());
        assertEquals(expected.state().contentHeight(), actual.state().contentHeight());
        for (int i = 0; i < expected.children().size(); i++) assertGeometry(child(expected, i), child(actual, i));
    }
}
