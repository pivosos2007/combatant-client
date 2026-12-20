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
import combatant.client.render.engine.renderer.ui.runtime.core.UiStyleLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlignContent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexWrap;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiFlexWrapTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec box(String key, float width, float height, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", width, "intrinsicHeight", height));
    }

    private static UiNode mount(UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return new UiReconciler().reconcile(null, node("root", type, style, Map.of(), children));
    }

    private static UiLayoutEngine layout(UiNode root, float width, float height) {
        var engine = new UiLayoutEngine(new UiTextRenderer());
        engine.layout(root, null, 0, 0, width, height);
        return engine;
    }

    private static void near(double expected, double actual) {
        assertTrue(Math.abs(expected - actual) <= 0.0002 * Math.max(1.0, Math.abs(expected)),
                () -> "expected " + expected + " but was " + actual);
    }

    private static void bounds(UiNode node, float x, float y, float width, float height) {
        near(x, node.bounds().x());
        near(y, node.bounds().y());
        near(width, node.bounds().width());
        near(height, node.bounds().height());
    }

    @Test void wrapBreaksRowLinesWithLineGapAndIntrinsicExtent() {
        var root = mount(UiNodeType.ROW, UiStyle.builder().width(100).height(200)
                        .flexWrap(UiFlexWrap.WRAP).gap(5).lineGap(7).build(),
                box("a", 40, 20, UiStyle.DEFAULT),
                box("b", 40, 10, UiStyle.DEFAULT),
                box("c", 40, 30, UiStyle.DEFAULT));
        var engine = layout(root, 100, 200);
        bounds(root.children().get(0), 0, 0, 40, 20);
        bounds(root.children().get(1), 45, 0, 40, 10);
        bounds(root.children().get(2), 0, 27, 40, 30);
        near(85, root.state().contentWidth());
        near(57, root.state().contentHeight());
        engine.layout(root, null, 0, 0, 100, 200);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void wrapColumnProducesColumnsAndNestedWrapKeepsScratchIsolated() {
        var root = mount(UiNodeType.COLUMN, UiStyle.builder().width(200).height(100)
                        .flexWrap(UiFlexWrap.WRAP).gap(5).lineGap(8).build(),
                box("a", 20, 40, UiStyle.DEFAULT),
                box("b", 20, 40, UiStyle.DEFAULT),
                box("c", 20, 40, UiStyle.DEFAULT));
        layout(root, 200, 100);
        bounds(root.children().get(0), 0, 0, 20, 40);
        bounds(root.children().get(1), 0, 45, 20, 40);
        bounds(root.children().get(2), 28, 0, 20, 40);
        near(48, root.state().contentWidth());
        near(85, root.state().contentHeight());

        UiNodeSpec nested = node("nested", UiNodeType.ROW, UiStyle.builder().width(70).height(50)
                        .flexWrap(UiFlexWrap.WRAP).gap(5).lineGap(6).build(), Map.of(),
                box("x", 30, 10, UiStyle.DEFAULT),
                box("y", 30, 10, UiStyle.DEFAULT),
                box("z", 30, 20, UiStyle.DEFAULT));
        var outer = mount(UiNodeType.COLUMN, UiStyle.builder().width(100).height(100).build(), nested);
        layout(outer, 100, 100);
        var child = outer.children().getFirst();
        bounds(child.children().get(0), 0, 0, 30, 10);
        bounds(child.children().get(1), 35, 0, 30, 10);
        bounds(child.children().get(2), 0, 16, 30, 20);
        near(65, child.state().contentWidth());
        near(36, child.state().contentHeight());
    }

    @Test void justifyAroundAndEvenlyUseRemainingMainSpaceAfterGap() {
        for (boolean wrap : new boolean[]{false, true}) {
            for (var justify : List.of(UiJustify.AROUND, UiJustify.EVENLY)) {
                var style = UiStyle.builder().width(100).height(50).gap(10).justify(justify);
                if (wrap) style.flexWrap(UiFlexWrap.WRAP);
                var root = mount(UiNodeType.ROW, style.build(),
                        box("a", 20, 10, UiStyle.DEFAULT),
                        box("b", 20, 10, UiStyle.DEFAULT));
                layout(root, 100, 50);
                double leading = justify == UiJustify.AROUND ? 12.5 : 50.0 / 3.0;
                double extra = justify == UiJustify.AROUND ? 25.0 : 50.0 / 3.0;
                near(leading, root.children().get(0).bounds().x());
                near(leading + 20 + 10 + extra, root.children().get(1).bounds().x());
            }
        }
    }

    @Test void alignSelfOverridesCrossAlignmentAndStretch() {
        var root = mount(UiNodeType.ROW, UiStyle.builder().width(100).height(40).build(),
                box("end", 20, 10, UiStyle.builder().alignSelf(UiAlign.END).build()),
                box("base", 20, 20, UiStyle.DEFAULT),
                box("center", 20, 10, UiStyle.builder().alignSelf(UiAlign.CENTER).build()),
                box("stretch", 20, 10, UiStyle.builder().alignSelf(UiAlign.STRETCH).build()));
        layout(root, 100, 40);
        bounds(root.children().get(0), 0, 30, 20, 10);
        bounds(root.children().get(1), 20, 0, 20, 20);
        bounds(root.children().get(2), 40, 15, 20, 10);
        bounds(root.children().get(3), 60, 0, 20, 40);
    }

    @Test void alignContentPacksStretchesAndDistributesWrappedLines() {
        for (var mode : List.of(UiAlignContent.START, UiAlignContent.CENTER, UiAlignContent.END)) {
            var root = mount(UiNodeType.ROW, UiStyle.builder().width(100).height(100)
                            .flexWrap(UiFlexWrap.WRAP).alignContent(mode).build(),
                    box("a", 60, 20, UiStyle.DEFAULT),
                    box("b", 60, 20, UiStyle.DEFAULT),
                    box("c", 60, 20, UiStyle.DEFAULT));
            layout(root, 100, 100);
            float y = switch (mode) {
                case CENTER -> 20;
                case END -> 40;
                default -> 0;
            };
            bounds(root.children().get(0), 0, y, 60, 20);
            bounds(root.children().get(1), 0, y + 20, 60, 20);
            bounds(root.children().get(2), 0, y + 40, 60, 20);
        }
        for (var mode : List.of(UiAlignContent.BETWEEN, UiAlignContent.AROUND, UiAlignContent.EVENLY)) {
            var root = mount(UiNodeType.ROW, UiStyle.builder().width(100).height(100)
                            .flexWrap(UiFlexWrap.WRAP).alignContent(mode).build(),
                    box("a", 60, 20, UiStyle.DEFAULT),
                    box("b", 60, 20, UiStyle.DEFAULT));
            layout(root, 100, 100);
            double secondY = switch (mode) {
                case BETWEEN -> 80;
                case AROUND -> 65;
                default -> 60;
            };
            bounds(root.children().get(0), 0, switch (mode) {
                case AROUND -> 15;
                case EVENLY -> 20;
                default -> 0;
            }, 60, 20);
            near(secondY, root.children().get(1).bounds().y());
        }
        var stretched = mount(UiNodeType.ROW, UiStyle.builder().width(100).height(100)
                        .flexWrap(UiFlexWrap.WRAP).alignContent(UiAlignContent.STRETCH)
                        .align(UiAlign.STRETCH).build(),
                box("a", 60, 20, UiStyle.DEFAULT),
                box("b", 60, 20, UiStyle.DEFAULT));
        layout(stretched, 100, 100);
        near(50, stretched.children().get(0).bounds().height());
        near(50, stretched.children().get(1).bounds().y());
        near(50, stretched.children().get(1).bounds().height());
    }

    @Test void wrappedFlexInputsInvalidateRetainedLayout() {
        UiStyle base = UiStyle.builder().width(100).height(100).build();
        List<UiStyle> changed = List.of(
                UiStyle.builder(base).flexWrap(UiFlexWrap.WRAP).build(),
                UiStyle.builder(base).lineGap(4).build(),
                UiStyle.builder(base).alignSelf(UiAlign.END).build(),
                UiStyle.builder(base).alignContent(UiAlignContent.END).build());
        for (UiStyle next : changed) {
            assertTrue(UiStyleLayoutDependency.requiresLayout(UiNodeType.ROW, base, next));
        }
        assertFalse(UiStyleLayoutDependency.requiresLayout(UiNodeType.ROW, base,
                UiStyle.builder(base).build()));

        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, node("root", UiNodeType.ROW, base, Map.of(),
                box("a", 60, 20, UiStyle.DEFAULT), box("b", 60, 20, UiStyle.DEFAULT)));
        layout(root, 100, 100);
        assertFalse(root.measureDirty());
        assertSame(root, reconciler.reconcile(root, node("root", UiNodeType.ROW, changed.getFirst(), Map.of(),
                box("a", 60, 20, UiStyle.DEFAULT), box("b", 60, 20, UiStyle.DEFAULT))));
        assertTrue(root.measureDirty());
        assertTrue(root.assignmentDirty());
        layout(root, 100, 100);
        bounds(root.children().get(1), 0, 20, 60, 20);
    }
}
