/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexBasis;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiFlexBasisTest {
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

    private static UiStyle basis(UiFlexBasis basis) { return UiStyle.builder().flexBasis(basis).build(); }
    private static UiNode mount(UiNodeSpec spec) { return new UiReconciler().reconcile(null, spec); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode node, int i) { return node.children().get(i); }

    @Test void basisValidationAndBuilderCopy() {
        assertThrows(IllegalArgumentException.class, () -> UiFlexBasis.logical(-1));
        assertThrows(IllegalArgumentException.class, () -> UiFlexBasis.fraction(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> UiFlexBasis.fraction(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new UiFlexBasis(UiFlexBasis.Kind.AUTO, 1));
        assertThrows(IllegalArgumentException.class, () -> UiFlexBasis.fraction(2).resolve(Float.MAX_VALUE, true, 0));
        var b = UiFlexBasis.fraction(1.5f);
        assertEquals(60f, b.resolve(40, true, 18));
        assertEquals(18f, b.resolve(40, false, 18));
        assertEquals(0f, b.resolve(0, true, 18));
        assertEquals(0, Float.floatToRawIntBits(UiFlexBasis.logical(-0.0f).value()));
        var style = basis(b);
        assertSame(b, UiStyle.builder(style).opacity(0.5f).build().flexBasis());
        assertEquals(UiFlexBasis.AUTO, UiStyle.DEFAULT.flexBasis());
    }

    @Test void explicitBasisReplacesOnlyParentFacingIntrinsicMainSize() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 100, 8, basis(UiFlexBasis.logical(20))),
                leaf("b", 10, 9, UiStyle.DEFAULT)));
        engine().layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        assertEquals(30f, root.bounds().width());
        assertEquals(100f, child(root, 0).measuredWidth());
        assertEquals(20f, child(root, 0).bounds().width());
        assertEquals(20f, child(root, 1).bounds().x());
    }

    @Test void explicitWidthRemainsFixedDespiteBasisAndGrow() {
        var fixed = UiStyle.builder().width(40).flexBasis(UiFlexBasis.logical(5)).grow(10).build();
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 100, 10, fixed), leaf("b", 10, 10, UiStyle.builder().grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(40f, child(root, 0).bounds().width());
        assertEquals(60f, child(root, 1).bounds().width());
    }

    @Test void zeroBasisAndPercentageBasisDistributeGrow() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 90, 8, UiStyle.builder().flexBasis(UiFlexBasis.logical(0)).grow(1).build()),
                leaf("b", 90, 8, UiStyle.builder().flexBasis(UiFlexBasis.fraction(0.2f)).grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(40f, child(root, 0).bounds().width());
        assertEquals(60f, child(root, 1).bounds().width());
    }

    @Test void columnBasisUsesInnerHeightBeforeMarginAndGap() {
        var root = mount(box("root", UiNodeType.COLUMN, UiStyle.builder().padding(10).gap(4).build(),
                leaf("a", 8, 8, UiStyle.builder().margin(3).flexBasis(UiFlexBasis.fraction(0.5f)).build()),
                leaf("b", 8, 10, UiStyle.DEFAULT)));
        engine().layout(root, null, 0, 0, 100, 100);
        assertEquals(40f, child(root, 0).bounds().height());
        assertEquals(13f, child(root, 0).bounds().y());
        assertEquals(60f, child(root, 1).bounds().y());
    }

    @Test void percentBasisParticipatesInShrinkAndMinimumFreeze() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 10, 10, UiStyle.builder().flexBasis(UiFlexBasis.fraction(0.8f)).shrink(1).minWidth(60).build()),
                leaf("b", 20, 10, UiStyle.builder().flexBasis(UiFlexBasis.fraction(0.8f)).shrink(1).build())));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(60f, child(root, 0).bounds().width());
        assertEquals(40f, child(root, 1).bounds().width());
    }

    @Test void finiteMaxAloneDoesNotResolvePercentageDuringIntrinsicSizing() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().maxWidth(60).build(),
                leaf("a", 60, 10, basis(UiFlexBasis.fraction(0.5f)))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 60, 20);
        assertEquals(30f, child(root, 0).bounds().width());
        var before = root.bounds();
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 20);
        assertEquals(before, root.bounds());
        assertEquals(60f, child(root, 0).bounds().width());
        engine.layout(root, null, 0, 0, 60, 20);
        assertEquals(before, root.bounds());
        assertEquals(30f, child(root, 0).bounds().width());
    }

    @Test void definiteAllocationReachesNestedMainAxisEvenAtEqualBounds() {
        var inner = box("inner", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 60, 10, basis(UiFlexBasis.fraction(0.5f))));
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT, inner));
        var engine = engine();
        engine.layout(root, null, 0, 0, 60, 20);
        var before = child(root, 0).bounds();
        assertEquals(30f, child(child(root, 0), 0).bounds().width());
        engine.layout(root, null, 0, 0, UiLayoutProposal.UNBOUNDED, 20);
        assertEquals(before, child(root, 0).bounds());
        assertEquals(60f, child(child(root, 0), 0).bounds().width());
        engine.layout(root, null, 0, 0, 60, 20);
        assertEquals(30f, child(child(root, 0), 0).bounds().width());
    }

    @Test void softCrossLimitDiffersFromStretchAndFixedBasis() {
        var inner = box("inner", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 60, 10, basis(UiFlexBasis.fraction(0.5f))));
        var root = mount(box("root", UiNodeType.COLUMN, UiStyle.DEFAULT, inner));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(60f, child(child(root, 0), 0).bounds().width());
        root = mount(box("root", UiNodeType.COLUMN, UiStyle.builder().align(UiAlign.STRETCH).build(), inner));
        engine().layout(root, null, 0, 0, 100, 20);
        assertEquals(50f, child(child(root, 0), 0).bounds().width());
        var fixedBasis = box("fixed", UiNodeType.ROW, basis(UiFlexBasis.logical(80)), inner.children().getFirst());
        root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT, fixedBasis));
        engine().layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        assertEquals(80f, root.bounds().width());
        assertEquals(40f, child(child(root, 0), 0).bounds().width());
    }

    @Test void scrollPercentUsesViewportRatherThanExpandedContent() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().overflow(UiOverflow.SCROLL_X).build(),
                leaf("a", 5, 10, basis(UiFlexBasis.fraction(1.5f))),
                leaf("b", 5, 10, basis(UiFlexBasis.fraction(0.5f)))));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(200f, root.state().contentWidth());
        assertEquals(150f, child(root, 0).bounds().width());
        assertEquals(50f, child(root, 1).bounds().width());
        engine.layout(root, null, 0, 0, 40, 20);
        assertEquals(80f, root.state().contentWidth());
        assertEquals(60f, child(root, 0).bounds().width());
    }

    @Test void zeroParentIsDefiniteAndAbsoluteChildrenIgnoreBasis() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 90, 10, basis(UiFlexBasis.fraction(0.5f))),
                leaf("abs", 20, 10, UiStyle.builder().absolute(true).offsetX(1)
                        .flexBasis(UiFlexBasis.logical(100)).width(20).build())));
        engine().layout(root, null, 0, 0, 0, 20);
        assertEquals(0f, child(root, 0).bounds().width());
        assertEquals(20f, child(root, 1).bounds().width());
        assertEquals(0f, root.state().contentWidth());
    }

    @Test void styleChangeInvalidatesRetainedBasisButEqualBasisDoesNot() {
        var spec = box("root", UiNodeType.ROW, UiStyle.DEFAULT, leaf("a", 60, 10, basis(UiFlexBasis.logical(20))));
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, spec);
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 20);
        var original = child(root, 0);
        var next = box("root", UiNodeType.ROW, UiStyle.DEFAULT, leaf("a", 60, 10, basis(UiFlexBasis.logical(40))));
        root = reconciler.reconcile(root, next);
        assertSame(original, child(root, 0));
        assertTrue(root.measureDirty());
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(40f, original.bounds().width());
        root = reconciler.reconcile(root, box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("a", 60, 10, basis(UiFlexBasis.logical(40)))));
        engine.layout(root, null, 0, 0, 100, 20);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void warmAndColdMixedBasesAgreeAcrossDefiniteAndIntrinsicAxes() {
        var random = new Random(0x3714);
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

    private static UiNodeSpec tree(Random random, String key, int depth) {
        var style = UiStyle.builder().grow(random.nextInt(3)).shrink(random.nextInt(3))
                .padding(random.nextInt(3)).gap(random.nextInt(3))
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
