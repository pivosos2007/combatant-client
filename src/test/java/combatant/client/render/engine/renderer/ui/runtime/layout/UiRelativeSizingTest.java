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
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiRelativeSizingTest {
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

    private static final float U = UiRelativeSizing.UNSET;
    private static UiStyle relative(float w, float h) { return UiStyle.builder().relativeSizing(UiRelativeSizing.size(w, h)).build(); }
    private static UiNode mount(UiNodeSpec spec) { return new UiReconciler().reconcile(null, spec); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode node, int i) { return node.children().get(i); }

    @Test void validationCopyAndFixedPrecedence() {
        assertThrows(IllegalArgumentException.class, () -> UiRelativeSizing.size(-1, U));
        assertThrows(IllegalArgumentException.class, () -> UiRelativeSizing.size(U, Float.POSITIVE_INFINITY));
        var sizing = new UiRelativeSizing(0.5f, U, 0.1f, U, 0.8f, U);
        var style = UiStyle.builder().relativeSizing(sizing).build();
        assertSame(sizing, UiStyle.builder(style).opacity(0.2f).build().relativeSizing());
        assertEquals(50f, style.resolveWidth(5, 100, true));
        assertEquals(5f, style.resolveWidth(5, 100, false));
        assertEquals(30f, UiStyle.builder(style).width(30).build().resolveWidth(5, 100, true));
        assertEquals(50f, UiStyle.builder().width(30).relativeSizing(sizing).build().resolveWidth(5, 100, true));
        assertEquals(60f, UiStyle.builder(style).minWidth(60).build().resolveWidth(5, 100, true));
        assertEquals(20f, UiStyle.builder(style).maxWidth(20).build().resolveWidth(5, 100, true));
        assertEquals(0, Float.floatToRawIntBits(UiRelativeSizing.size(-0.0f, U).width()));
        assertThrows(IllegalArgumentException.class, () -> relative(2, U).resolveWidth(0, Float.MAX_VALUE, true));
    }

    @Test void rootFractionsUseExternalProposalAndInnerChildrenUseResolvedViewport() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder(relative(0.5f, 0.5f)).padding(5).build(),
                leaf("a", 80, 80, relative(0.5f, 0.5f))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 200, 100);
        assertEquals(100f, root.bounds().width());
        assertEquals(50f, root.bounds().height());
        assertEquals(new UiBounds(5, 5, 45, 20), child(root, 0).bounds());
        engine.layout(root, null, 0, 0, 100, 60);
        assertEquals(new UiBounds(5, 5, 20, 10), child(root, 0).bounds());
    }

    @Test void explicitRelativeSizeIsFixedAndBeatsFlexBasis() {
        var fixed = UiStyle.builder(relative(0.4f, U)).flexBasis(UiFlexBasis.logical(1)).grow(10).shrink(10).build();
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 80, 10, fixed), leaf("b", 10, 10, UiStyle.builder().grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(40f, child(root, 0).bounds().width());
        assertEquals(60f, child(root, 1).bounds().width());
    }

    @Test void fractionMinMaxParticipateInFlexFreezingOnBothAxes() {
        var cap = new UiRelativeSizing(U, U, U, U, 0.3f, 0.3f);
        var floor = new UiRelativeSizing(U, U, 0.6f, 0.6f, U, U);
        for (var type : new UiNodeType[]{UiNodeType.ROW, UiNodeType.COLUMN}) {
            boolean row = type == UiNodeType.ROW;
            var grow = mount(box("root", type, UiStyle.DEFAULT,
                    leaf("a", 20, 20, UiStyle.builder().relativeSizing(cap).grow(1).build()),
                    leaf("b", 20, 20, UiStyle.builder().grow(1).build())));
            engine().layout(grow, null, 0, 0, 100, 100);
            assertEquals(30f, row ? child(grow, 0).bounds().width() : child(grow, 0).bounds().height(), 0.0001f);
            assertEquals(70f, row ? child(grow, 1).bounds().width() : child(grow, 1).bounds().height(), 0.0001f);
            var shrink = mount(box("root", type, UiStyle.DEFAULT,
                    leaf("a", 80, 80, UiStyle.builder().relativeSizing(floor).shrink(1).build()),
                    leaf("b", 80, 80, UiStyle.builder().shrink(1).build())));
            engine().layout(shrink, null, 0, 0, 100, 100);
            assertEquals(60f, row ? child(shrink, 0).bounds().width() : child(shrink, 0).bounds().height(), 0.0001f);
            assertEquals(40f, row ? child(shrink, 1).bounds().width() : child(shrink, 1).bounds().height(), 0.0001f);
        }
    }

    @Test void zeroAndUnboundedReferencesAreNotInterchangeable() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().maxWidth(80).build(),
                leaf("a", 80, 10, relative(0.5f, U))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 20);
        var before = root.bounds();
        assertEquals(40f, child(root, 0).bounds().width());
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 20);
        assertEquals(before, root.bounds());
        assertEquals(80f, child(root, 0).bounds().width());
        engine.layout(root, null, 0, 0, 0, 20);
        assertEquals(0f, child(root, 0).bounds().width());
    }

    @Test void sameUpperLimitButDifferentMinimumMustNotReuseOldMeasurement() {
        var floor = new UiRelativeSizing(U, U, 0.5f, U, U, U);
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                box("a", UiNodeType.COLUMN, UiStyle.builder().relativeSizing(floor).maxWidth(100).build(),
                        leaf("b", 5, 10, UiStyle.DEFAULT))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 20);
        assertEquals(40f, child(root, 0).measuredWidth());
        engine.layout(root, null, 0, 0, 120, 20);
        assertEquals(60f, child(root, 0).measuredWidth());
        assertEquals(60f, child(root, 0).bounds().width());
    }

    @Test void relativeDimensionsEstablishDefiniteAxesForNestedChildren() {
        var root = mount(box("root", UiNodeType.COLUMN, UiStyle.DEFAULT,
                box("a", UiNodeType.ROW, relative(0.5f, U), leaf("b", 90, 8, relative(0.5f, U)))));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(50f, child(root, 0).bounds().width());
        assertEquals(25f, child(child(root, 0), 0).bounds().width());
    }

    @Test void equalNativeBoundsStillPropagateChangedRelativeDefiniteness() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().maxWidth(80).build(),
                box("a", UiNodeType.ROW, relative(1, U), leaf("b", 80, 10, relative(0.5f, U)))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 20);
        var oldBounds = child(root, 0).bounds();
        assertEquals(40f, child(child(root, 0), 0).bounds().width());
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 20);
        assertEquals(oldBounds, child(root, 0).bounds());
        assertEquals(80f, child(child(root, 0), 0).bounds().width());
        engine.layout(root, null, 0, 0, 80, 20);
        assertEquals(oldBounds, child(root, 0).bounds());
        assertEquals(40f, child(child(root, 0), 0).bounds().width());
    }

    @Test void percentagesIgnoreExpandedScrollExtentAndMargins() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().padding(5).overflow(UiOverflow.SCROLL_X).build(),
                leaf("a", 10, 10, relative(1.5f, U)),
                leaf("b", 10, 10, UiStyle.builder(relative(0.5f, U)).margin(3).build())));
        var engine = engine();
        engine.layout(root, null, 0, 0, 110, 30);
        assertEquals(206f, root.state().contentWidth());
        assertEquals(150f, child(root, 0).bounds().width());
        assertEquals(50f, child(root, 1).bounds().width());
        assertEquals(158f, child(root, 1).bounds().x());
        root.state().setScroll(20, 0);
        engine.layout(root, null, 0, 0, 110, 30);
        assertEquals(0, engine.measuredNodes());
        assertEquals(138f, child(root, 1).bounds().x());
    }

    @Test void absoluteAndVectorUseViewportBeforeInsets() {
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT,
                leaf("a", 10, 10, UiStyle.builder(relative(0.5f, 0.25f)).absolute(true).offsetRight(10).offsetBottom(3).build())));
        engine().layout(root, null, 0, 0, 100, 80);
        assertEquals(new UiBounds(40, 57, 50, 20), child(root, 0).bounds());
        assertEquals(0f, root.state().contentWidth());
        var vector = mount(box("root", UiNodeType.VECTOR, UiStyle.DEFAULT, leaf("a", 10, 10, relative(0.5f, 0.25f))));
        engine().layout(vector, null, 0, 0, 100, 80);
        assertEquals(new UiBounds(0, 0, 50, 20), child(vector, 0).bounds());
    }

    @Test void fractionChangeInvalidatesAndEqualReplacementDoesNot() {
        var r = new UiReconciler();
        var root = r.reconcile(null, box("root", UiNodeType.ROW, UiStyle.DEFAULT, leaf("a", 30, 10, relative(0.25f, U))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 20);
        var a = child(root, 0);
        root = r.reconcile(root, box("root", UiNodeType.ROW, UiStyle.DEFAULT, leaf("a", 30, 10, relative(0.5f, U))));
        assertSame(a, child(root, 0));
        assertTrue(root.measureDirty());
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(50f, a.bounds().width());
        root = r.reconcile(root, box("root", UiNodeType.ROW, UiStyle.DEFAULT, leaf("a", 30, 10, relative(0.5f, U))));
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void warmAndColdMixedRelativeSizingAgree() {
        var random = new Random(0x3814);
        for (int i = 0; i < 80; i++) {
            var spec = tree(random, "root", 3);
            var root = mount(spec);
            var engine = engine();
            for (int j = 0; j < 5; j++) {
                var proposal = new UiLayoutProposal(j == 1 || j == 4 ? UiLayoutProposal.UNBOUNDED : random.nextInt(90),
                        j == 2 || j == 4 ? UiLayoutProposal.UNBOUNDED : random.nextInt(90));
                engine.layout(root, null, 0, 0, proposal);
                var cold = mount(spec);
                engine().layout(cold, null, 0, 0, proposal);
                compare(cold, root);
                engine.layout(root, null, 0, 0, proposal);
                assertEquals(0, engine.measuredNodes());
                assertEquals(0, engine.assignedNodes());
            }
        }
    }

    private static float fraction(Random random) {
        return random.nextBoolean() ? U : random.nextInt(5) * 0.25f;
    }
    private static UiNodeSpec tree(Random random, String key, int depth) {
        var style = UiStyle.builder().grow(random.nextInt(3)).shrink(random.nextInt(3))
                .padding(random.nextInt(3)).gap(random.nextInt(3))
                .relativeSizing(new UiRelativeSizing(fraction(random), fraction(random), fraction(random),
                        fraction(random), fraction(random), fraction(random)))
                .align(UiAlign.values()[random.nextInt(UiAlign.values().length)])
                .flexBasis(switch (random.nextInt(3)) {
                    case 0 -> UiFlexBasis.logical(random.nextInt(70));
                    case 1 -> UiFlexBasis.fraction(random.nextInt(5) * 0.25f);
                    default -> UiFlexBasis.AUTO;
                });
        if (random.nextInt(4) == 0) style.maxWidth(random.nextInt(80));
        if (random.nextInt(4) == 0) style.maxHeight(random.nextInt(80));
        if (random.nextInt(7) == 0) style.width(random.nextInt(80));
        if (random.nextInt(7) == 0) style.height(random.nextInt(80));
        if (depth == 0) return leaf(key, random.nextInt(80), random.nextInt(70), style.build());
        UiNodeType type = switch (random.nextInt(3)) {
            case 0 -> UiNodeType.ROW;
            case 1 -> UiNodeType.COLUMN;
            default -> UiNodeType.STACK;
        };
        if (random.nextInt(4) == 0) style.overflow(UiOverflow.SCROLL_X);
        var children = new UiNodeSpec[1 + random.nextInt(3)];
        for (int i = 0; i < children.length; i++) children[i] = tree(random, key + ":" + i, depth - 1);
        return box(key, type, style.build(), children);
    }

    private static void compare(UiNode expected, UiNode actual) {
        assertEquals(expected.bounds(), actual.bounds());
        assertEquals(expected.measuredWidth(), actual.measuredWidth());
        assertEquals(expected.measuredHeight(), actual.measuredHeight());
        assertEquals(expected.state().contentWidth(), actual.state().contentWidth());
        assertEquals(expected.state().contentHeight(), actual.state().contentHeight());
        assertEquals(expected.children().size(), actual.children().size());
        for (int i = 0; i < expected.children().size(); i++) compare(child(expected, i), child(actual, i));
    }
}
