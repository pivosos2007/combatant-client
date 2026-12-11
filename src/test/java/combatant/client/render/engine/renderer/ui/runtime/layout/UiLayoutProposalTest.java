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
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiLayoutProposalTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec shape(String key, float width, float height, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", width, "intrinsicHeight", height));
    }

    private static UiNodeSpec container(String key, UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return node(key, type, style, Map.of(), children);
    }

    private static UiNode mount(UiNodeSpec spec) {
        return new UiReconciler().reconcile(null, spec);
    }

    private static UiLayoutEngine engine() {
        return new UiLayoutEngine(new UiTextRenderer());
    }

    @Test
    void zeroAndUnboundedAreDifferentProposals() {
        var p = new UiLayoutProposal(-0.0f, UiLayoutProposal.UNBOUNDED);
        assertEquals(0, Float.floatToRawIntBits(p.width()));
        assertTrue(p.widthDefinite());
        assertFalse(p.heightDefinite());
        assertFalse(UiLayoutProposal.INTRINSIC.widthDefinite());
        assertThrows(IllegalArgumentException.class, () -> new UiLayoutProposal(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new UiLayoutProposal(0, Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new UiLayoutProposal(0, Float.NEGATIVE_INFINITY));
    }

    @Test
    void intrinsicRootCanResolveOneAxisIndependently() {
        var root = mount(shape("root", 80, 45, UiStyle.DEFAULT));
        var engine = engine();
        engine.layout(root, null, 2, 3, new UiLayoutProposal(30, UiLayoutProposal.UNBOUNDED));
        assertEquals(new UiBounds(2, 3, 30, 45), root.bounds());
        assertEquals(30f, root.measuredWidth());
        assertEquals(80f, root.state().contentWidth());
        engine.layout(root, null, 2, 3, 0, UiLayoutProposal.UNBOUNDED);
        assertEquals(new UiBounds(2, 3, 0, 45), root.bounds());
        engine.layout(root, null, 2, 3, UiLayoutProposal.INTRINSIC);
        assertEquals(new UiBounds(2, 3, 80, 45), root.bounds());
        engine.layout(root, null, 2, 3, UiLayoutProposal.INTRINSIC);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test
    void nestedCrossAxisProposalAccountsForPaddingAndMargin() {
        var child = shape("leaf", 120, 25, UiStyle.builder().margin(5).build());
        var root = mount(container("root", UiNodeType.COLUMN, UiStyle.builder().padding(10).build(), child));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 100);
        var leaf = root.children().getFirst();
        assertEquals(50f, leaf.measuredWidth());
        assertEquals(120f, leaf.state().contentWidth());
        assertEquals(new UiBounds(15, 15, 50, 25), leaf.bounds());
        assertEquals(80f, root.measuredWidth());
        engine.layout(root, null, 0, 0, 60, 100);
        assertEquals(30f, leaf.measuredWidth());
        assertEquals(2, engine.measuredNodes());
    }

    @Test
    void explicitAndMinimumSizesRemainAuthoritative() {
        var fixed = shape("fixed", 100, 10, UiStyle.builder().width(80).maxWidth(70).build());
        var minimum = shape("minimum", 5, 10, UiStyle.builder().minWidth(40).build());
        var root = mount(container("root", UiNodeType.COLUMN, UiStyle.DEFAULT, fixed, minimum));
        engine().layout(root, null, 0, 0, 20, 100);
        assertEquals(70f, root.children().get(0).measuredWidth());
        assertEquals(70f, root.children().get(0).bounds().width());
        assertEquals(40f, root.children().get(1).measuredWidth());
        assertEquals(40f, root.children().get(1).bounds().width());
        assertEquals(20f, root.bounds().width());
    }

    @Test
    void intrinsicMainAxisBasesSurviveUntilFlexShrink() {
        var shrink = UiStyle.builder().shrink(1).build();
        var root = mount(container("root", UiNodeType.ROW, UiStyle.DEFAULT,
                shape("a", 80, 12, shrink), shape("b", 80, 12, shrink)));
        engine().layout(root, null, 0, 0, 100, 30);
        assertEquals(80f, root.children().get(0).measuredWidth());
        assertEquals(80f, root.children().get(1).measuredWidth());
        assertEquals(new UiBounds(0, 0, 50, 12), root.children().get(0).bounds());
        assertEquals(new UiBounds(50, 0, 50, 12), root.children().get(1).bounds());
    }

    @Test
    void rowCursorAdvancesByClampedAllocation() {
        var root = mount(container("root", UiNodeType.ROW, UiStyle.DEFAULT,
                shape("capped", 20, 10, UiStyle.builder().maxWidth(30).grow(1).build()),
                shape("auto", 20, 10, UiStyle.builder().grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 40);
        var first = root.children().get(0);
        var second = root.children().get(1);
        assertEquals(30f, first.bounds().width());
        assertEquals(first.bounds().right(), second.bounds().x());
        assertEquals(70f, second.bounds().width());
    }

    @Test
    void columnCursorAdvancesByActualFixedAllocation() {
        var root = mount(container("root", UiNodeType.COLUMN, UiStyle.DEFAULT,
                shape("fixed", 10, 20, UiStyle.builder().height(20).grow(1).build()),
                shape("auto", 10, 20, UiStyle.builder().grow(1).build())));
        engine().layout(root, null, 0, 0, 40, 100);
        var first = root.children().get(0);
        var second = root.children().get(1);
        assertEquals(20f, first.bounds().height());
        assertEquals(first.bounds().bottom(), second.bounds().y());
        assertEquals(80f, second.bounds().height());
    }

    @Test
    void scrollContentKeepsNaturalExtentAndViewportAnchors() {
        var scrollStyle = UiStyle.builder().width(60).height(40).overflow(UiOverflow.SCROLL_Y).build();
        var content = container("content", UiNodeType.COLUMN, UiStyle.DEFAULT,
                shape("body", 120, 150, UiStyle.DEFAULT));
        var overlay = shape("anchor", 10, 10, UiStyle.builder().absolute(true).offsetBottom(2).build());
        var root = mount(container("scroll", UiNodeType.SCROLL, scrollStyle, content, overlay));
        var engine = engine();
        engine.layout(root, null, 0, 0, 60, 40);
        assertEquals(new UiBounds(0, 0, 60, 40), root.bounds());
        assertEquals(150f, root.state().contentHeight());
        assertEquals(60f, root.state().contentWidth());
        var panel = root.children().getFirst();
        assertEquals(new UiBounds(0, 0, 60, 150), panel.bounds());
        assertEquals(150f, panel.children().getFirst().bounds().height());
        assertEquals(28f, root.children().get(1).bounds().y());
        root.state().setScroll(0, 30);
        engine.layout(root, null, 0, 0, 60, 40);
        assertEquals(0, engine.measuredNodes());
        assertEquals(-30f, panel.bounds().y());
        assertEquals(150f, panel.bounds().height());
    }

    @Test
    void absoluteChildInScrollUsesViewportProposalOnScrollingAxis() {
        var root = mount(container("scroll", UiNodeType.SCROLL,
                UiStyle.builder().width(60).height(40).overflow(UiOverflow.SCROLL_Y).build(),
                shape("body", 30, 200, UiStyle.DEFAULT),
                shape("anchor", 10, 100, UiStyle.builder().absolute(true).offsetY(5).offsetBottom(5).build())));
        engine().layout(root, null, 0, 0, 60, 40);
        var anchor = root.children().get(1);
        assertEquals(30f, anchor.measuredHeight());
        assertEquals(new UiBounds(0, 5, 10, 30), anchor.bounds());
        assertEquals(200f, root.state().contentHeight());
    }

    @Test
    void vectorChildrenUseResolvedViewportDimensions() {
        var root = mount(container("vector", UiNodeType.VECTOR, UiStyle.DEFAULT,
                shape("auto", 10, 10, UiStyle.DEFAULT),
                shape("fixed", 10, 10, UiStyle.builder().width(25).maxHeight(30).build())));
        engine().layout(root, null, 3, 4, 80, 60);
        assertEquals(new UiBounds(3, 4, 80, 60), root.children().get(0).bounds());
        assertEquals(new UiBounds(3, 4, 25, 30), root.children().get(1).bounds());
    }

    @Test
    void opposingAbsoluteAnchorsConstrainMeasureButStayOutOfFlow() {
        var anchorStyle = UiStyle.builder().absolute(true).offsetX(5).offsetRight(5).margin(3).build();
        var root = mount(container("root", UiNodeType.STACK, UiStyle.builder().padding(10).build(),
                shape("anchor", 120, 20, anchorStyle)));
        engine().layout(root, null, 0, 0, 100, 100);
        var anchor = root.children().getFirst();
        assertEquals(64f, anchor.measuredWidth());
        assertEquals(64f, anchor.bounds().width());
        assertEquals(18f, anchor.bounds().x());
        assertEquals(20f, root.measuredWidth());
        assertEquals(20f, root.measuredHeight());
    }

    @Test
    void resizeRemeasuresOnlyBranchesWithChangedEffectiveProposals() {
        var fixed = container("fixed", UiNodeType.COLUMN, UiStyle.builder().width(25).height(30).build(),
                shape("stable", 10, 10, UiStyle.DEFAULT));
        var responsive = shape("responsive", 80, 20, UiStyle.DEFAULT);
        var root = mount(container("root", UiNodeType.COLUMN, UiStyle.DEFAULT, fixed, responsive));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(4, engine.measuredNodes());
        var before = root.children().getFirst().children().getFirst().bounds();
        engine.layout(root, null, 0, 0, 40, 100);
        assertEquals(2, engine.measuredNodes());
        assertEquals(1, engine.skippedMeasures());
        assertEquals(2, engine.assignedNodes());
        assertSame(before, root.children().getFirst().children().getFirst().bounds());
        assertEquals(40f, root.children().get(1).measuredWidth());
        engine.layout(root, null, 0, 0, 40, 100);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test
    void equivalentCappedProposalsReuseMeasureAndAssignment() {
        var root = mount(container("root", UiNodeType.STACK, UiStyle.builder().maxWidth(80).maxHeight(50).build(),
                shape("body", 120, 100, UiStyle.DEFAULT)));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 100);
        engine.layout(root, null, 0, 0, 200, 300);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
        assertEquals(new UiBounds(0, 0, 80, 50), root.bounds());
        engine.layout(root, null, 5, 6, 200, 300);
        assertEquals(0, engine.measuredNodes());
        assertEquals(2, engine.assignedNodes());
    }

    @Test
    void invalidProposalDoesNotPoisonLastSuccessfulCache() {
        var root = mount(shape("root", 80, 45, UiStyle.DEFAULT));
        var engine = engine();
        engine.layout(root, null, 0, 0, 100, 50);
        var bounds = root.bounds();
        assertThrows(IllegalArgumentException.class, () -> engine.layout(root, null, 0, 0, Float.NaN, 50));
        assertThrows(IllegalArgumentException.class, () -> engine.layout(root, null, Float.POSITIVE_INFINITY, 0, 100, 50));
        assertSame(bounds, root.bounds());
        engine.layout(root, null, 0, 0, 100, 50);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test
    void resizeAndIntrinsicProposalsMatchColdGeometry() {
        var spec = container("root", UiNodeType.COLUMN, UiStyle.builder().padding(4).gap(3).build(),
                container("row", UiNodeType.ROW, UiStyle.DEFAULT,
                        shape("a", 35, 40, UiStyle.builder().shrink(1).build()),
                        shape("b", 70, 30, UiStyle.builder().shrink(1).build())),
                shape("c", 120, 10, UiStyle.builder().maxWidth(90).build()));
        var root = mount(spec);
        var engine = engine();
        for (var proposal : List.of(new UiLayoutProposal(150, 100), new UiLayoutProposal(40, 60),
                new UiLayoutProposal(0, 0), UiLayoutProposal.INTRINSIC,
                new UiLayoutProposal(150, 100))) {
            engine.layout(root, null, 5, 6, proposal);
            var cold = UiNode.fromSpec(spec);
            engine().layout(cold, null, 5, 6, proposal);
            compare(cold, root);
        }
    }

    private static void compare(UiNode expected, UiNode actual) {
        assertEquals(expected.bounds(), actual.bounds());
        assertEquals(expected.measuredWidth(), actual.measuredWidth());
        assertEquals(expected.measuredHeight(), actual.measuredHeight());
        assertEquals(expected.state().contentWidth(), actual.state().contentWidth());
        assertEquals(expected.state().contentHeight(), actual.state().contentHeight());
        assertEquals(expected.children().size(), actual.children().size());
        for (int i = 0; i < expected.children().size(); i++) compare(expected.children().get(i), actual.children().get(i));
    }
}
