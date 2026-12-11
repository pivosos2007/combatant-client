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
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexDirection;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiAllocatedMeasurementTest {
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

    private static UiNodeSpec verticalScroll(float bodyWidth, UiNodeSpec... extras) {
        var children = new UiNodeSpec[1 + extras.length];
        children[0] = container("body", UiNodeType.COLUMN, UiStyle.DEFAULT,
                shape("leaf", bodyWidth, 150, UiStyle.DEFAULT));
        System.arraycopy(extras, 0, children, 1, extras.length);
        var scroll = container("scroll", UiNodeType.SCROLL, UiStyle.builder().height(40)
                .overflow(UiOverflow.SCROLL_Y).flexDirection(UiFlexDirection.COLUMN).shrink(1).build(), children);
        return container("root", UiNodeType.ROW, UiStyle.DEFAULT, scroll,
                shape("sibling", 100, 40, UiStyle.builder().shrink(1).build()));
    }

    @Test void narrowedScrollViewportReproposesDescendantWidthWithoutChangingFlexBasis() {
        var root = mount(verticalScroll(100));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 40);
        var scroll = root.children().getFirst();
        var body = scroll.children().getFirst();
        assertEquals(100f, scroll.measuredWidth());
        assertEquals(100f, body.measuredWidth());
        assertEquals(100f, scroll.measuredContentWidth());
        assertEquals(new UiBounds(0, 0, 40, 40), scroll.bounds());
        assertEquals(new UiBounds(0, 0, 40, 150), body.bounds());
        assertEquals(40f, scroll.state().contentWidth());
        assertEquals(40f, body.state().contentWidth());
        assertEquals(150f, scroll.state().contentHeight());
        assertTrue(engine.allocationMeasurements() > 0);
        engine.layout(root, null, 0, 0, 80, 40);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void horizontalScrollKeepsIntrinsicWidthButReproposesAllocatedHeight() {
        var scroll = container("scroll", UiNodeType.SCROLL, UiStyle.builder().width(40)
                        .overflow(UiOverflow.SCROLL_X).flexDirection(UiFlexDirection.ROW).shrink(1).build(),
                container("body", UiNodeType.ROW, UiStyle.DEFAULT, shape("leaf", 150, 100, UiStyle.DEFAULT)));
        var root = mount(container("root", UiNodeType.COLUMN, UiStyle.DEFAULT, scroll,
                shape("sibling", 40, 100, UiStyle.builder().shrink(1).build())));
        engine().layout(root, null, 0, 0, 40, 80);
        var view = root.children().getFirst();
        assertEquals(new UiBounds(0, 0, 40, 40), view.bounds());
        assertEquals(100f, view.measuredHeight());
        assertEquals(40f, view.state().contentHeight());
        assertEquals(150f, view.state().contentWidth());
        assertEquals(new UiBounds(0, 0, 150, 40), view.children().getFirst().bounds());
    }

    @Test void scrollTranslationAndOriginChangeReuseBothMeasurementChannels() {
        var root = mount(verticalScroll(100));
        var engine = engine();
        engine.layout(root, null, 0, 0, 80, 40);
        var scroll = root.children().getFirst();
        var body = scroll.children().getFirst();
        scroll.state().setScroll(0, 20);
        engine.layout(root, null, 0, 0, 80, 40);
        assertEquals(0, engine.measuredNodes());
        assertEquals(-20f, body.bounds().y());
        engine.layout(root, null, 5, 6, 80, 40);
        assertEquals(0, engine.measuredNodes());
        assertEquals(new UiBounds(5, -14, 40, 150), body.bounds());
        assertEquals(100f, body.measuredWidth());
    }

    @Test void mutationInvalidatesAlternateMeasurementsThroughAncestors() {
        var root = mount(verticalScroll(100));
        var engine = engine();
        engine.layout(root, null, 0, 0, 90, 40);
        var scroll = root.children().getFirst();
        var body = scroll.children().getFirst();
        assertTrue(body.allocationMeasurement(45, UiLayoutProposal.UNBOUNDED, 0L, 0) != -1L);
        assertTrue(body.children().getFirst().patchFloatProp("intrinsicWidth", 200));
        assertEquals(-1L, body.allocationMeasurement(45, UiLayoutProposal.UNBOUNDED, 0L, 0));
        engine.layout(root, null, 0, 0, 90, 40);
        assertEquals(200f, scroll.measuredWidth());
        assertEquals(60f, scroll.bounds().width());
        assertEquals(60f, scroll.state().contentWidth());
        assertEquals(60f, body.state().contentWidth());
        var cold = mount(verticalScroll(200));
        engine().layout(cold, null, 0, 0, 90, 40);
        compare(cold, root);
    }

    @Test void opposingAbsoluteAnchorsAreRemeasuredAgainstAllocatedViewport() {
        var overlay = container("overlay", UiNodeType.COLUMN, UiStyle.builder().absolute(true)
                        .offsetX(2).offsetRight(3).build(), shape("content", 100, 12, UiStyle.DEFAULT));
        var root = mount(verticalScroll(100, overlay));
        engine().layout(root, null, 0, 0, 80, 40);
        var scroll = root.children().getFirst();
        var anchor = scroll.children().get(1);
        assertEquals(100f, anchor.measuredWidth());
        assertEquals(new UiBounds(2, 0, 35, 12), anchor.bounds());
        assertEquals(35f, anchor.state().contentWidth());
        assertEquals(150f, scroll.state().contentHeight());
        assertEquals(40f, scroll.state().contentWidth());
    }

    @Test void rawIntrinsicContentSurvivesProjectionWithPadding() {
        var leaf = shape("leaf", -5, 10, UiStyle.builder().padding(5).build());
        var child = container("child", UiNodeType.COLUMN, UiStyle.builder().grow(1).build(), leaf);
        var root = mount(container("root", UiNodeType.ROW, UiStyle.DEFAULT, child));
        engine().layout(root, null, 0, 0, 8, 30);
        var panel = root.children().getFirst();
        assertEquals(8f, panel.bounds().width());
        assertEquals(5f, panel.measuredWidth());
        assertEquals(5f, panel.children().getFirst().bounds().width());
        assertEquals(5f, panel.state().contentWidth());
    }

    @Test void finiteIntrinsicAndZeroProposalsDoNotDriftAcrossResizes() {
        var spec = verticalScroll(100);
        var root = mount(spec);
        var engine = engine();
        for (var proposal : List.of(new UiLayoutProposal(80, 40), new UiLayoutProposal(240, 40),
                new UiLayoutProposal(0, 40), UiLayoutProposal.INTRINSIC,
                new UiLayoutProposal(80, 40))) {
            engine.layout(root, null, 0, 0, proposal);
            var cold = mount(spec);
            engine().layout(cold, null, 0, 0, proposal);
            compare(cold, root);
        }
    }

    @Test void repeatedMixedNestedLayoutsMatchFreshAllocation() {
        var random = new Random(0x36A14L);
        for (int i = 0; i < 80; i++) {
            var spec = randomTree(random, "root", 3);
            var root = mount(spec);
            var engine = engine();
            for (int j = 0; j < 5; j++) {
                var proposal = new UiLayoutProposal(random.nextInt(160), random.nextInt(100));
                engine.layout(root, null, 3, 5, proposal);
                var cold = mount(spec);
                engine().layout(cold, null, 3, 5, proposal);
                compare(cold, root);
                engine.layout(root, null, 3, 5, proposal);
                assertEquals(0, engine.measuredNodes());
                assertEquals(0, engine.assignedNodes());
            }
        }
    }

    private static UiNodeSpec randomTree(Random random, String key, int depth) {
        var style = UiStyle.builder().grow(random.nextInt(3)).shrink(random.nextInt(3))
                .padding(random.nextInt(3)).margin(random.nextInt(3) - 1).gap(random.nextInt(3))
                .align(UiAlign.values()[random.nextInt(UiAlign.values().length)]);
        if (random.nextInt(4) == 0) style.maxWidth(5 + random.nextInt(50));
        if (random.nextInt(4) == 0) style.maxHeight(5 + random.nextInt(50));
        if (random.nextInt(5) == 0) style.minWidth(random.nextInt(12));
        if (random.nextInt(5) == 0) style.minHeight(random.nextInt(12));
        if (depth == 0) return shape(key, random.nextInt(80), random.nextInt(70), style.build());
        UiNodeType type = switch (random.nextInt(4)) {
            case 0 -> UiNodeType.ROW;
            case 1 -> UiNodeType.COLUMN;
            case 2 -> UiNodeType.STACK;
            default -> UiNodeType.SCROLL;
        };
        if (type == UiNodeType.SCROLL) style.overflow(random.nextBoolean() ? UiOverflow.SCROLL_X : UiOverflow.SCROLL_Y);
        var children = new UiNodeSpec[1 + random.nextInt(3)];
        for (int i = 0; i < children.length; i++) children[i] = randomTree(random, key + ":" + i, depth - 1);
        return container(key, type, style.build(), children);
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
