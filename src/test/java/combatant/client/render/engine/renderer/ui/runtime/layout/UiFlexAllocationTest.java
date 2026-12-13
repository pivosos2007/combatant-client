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
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiFlexAllocationTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec shape(String key, float basis, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", basis, "intrinsicHeight", basis));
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
        assertTrue(Math.abs(expected - actual) <= 0.0002 * Math.max(1.0, Math.abs(expected)));
    }

    @Test void growRedistributesAcrossMultipleCaps() {
        var root = mount(UiNodeType.ROW, UiStyle.DEFAULT,
                shape("a", 10, UiStyle.builder().grow(1).maxWidth(15).build()),
                shape("b", 10, UiStyle.builder().grow(2).maxWidth(35).build()),
                shape("c", 10, UiStyle.builder().grow(1).build()));
        layout(root, 100, 100);
        near(15, root.children().get(0).bounds().width());
        near(35, root.children().get(1).bounds().width());
        near(50, root.children().get(2).bounds().width());
        near(50, root.children().get(2).bounds().x());
    }

    @Test void shrinkRedistributesAcrossMinimums() {
        var root = mount(UiNodeType.COLUMN, UiStyle.DEFAULT,
                shape("a", 100, UiStyle.builder().shrink(1).minHeight(90).build()),
                shape("b", 80, UiStyle.builder().shrink(1).minHeight(50).build()),
                shape("c", 60, UiStyle.builder().shrink(1).build()));
        layout(root, 100, 160);
        near(90, root.children().get(0).bounds().height());
        near(50, root.children().get(1).bounds().height());
        near(20, root.children().get(2).bounds().height());
        near(140, root.children().get(2).bounds().y());
    }

    @Test void shrinkUsesActualFractionalBasis() {
        var shrink = UiStyle.builder().shrink(1).build();
        var root = mount(UiNodeType.ROW, UiStyle.DEFAULT, shape("a", .25f, shrink), shape("b", .75f, shrink), shape("zero", 0, shrink));
        layout(root, .5f, 20);
        near(.125, root.children().get(0).bounds().width());
        near(.375, root.children().get(1).bounds().width());
        near(0, root.children().get(2).bounds().width());
    }

    @Test void fixedAndAbsoluteChildrenDoNotConsumeFlexShares() {
        var root = mount(UiNodeType.ROW, UiStyle.builder().gap(5).padding(10).build(),
                shape("fixed", 20, UiStyle.builder().width(20).grow(100).margin(2).build()),
                shape("overlay", 10, UiStyle.builder().absolute(true).grow(100).offsetRight(0).build()),
                shape("flex", 10, UiStyle.builder().grow(1).build()));
        layout(root, 100, 40);
        near(20, root.children().get(0).bounds().width());
        near(80, root.children().get(1).bounds().x());
        near(51, root.children().get(2).bounds().width());
        near(39, root.children().get(2).bounds().x());
    }

    @Test void justifyUsesLeftoverAfterAllGrowItemsFreeze() {
        for (var justify : List.of(UiJustify.START, UiJustify.CENTER, UiJustify.END, UiJustify.BETWEEN)) {
            var capped = UiStyle.builder().grow(1).maxWidth(20).build();
            var root = mount(UiNodeType.ROW, UiStyle.builder().justify(justify).gap(10).build(),
                    shape("a", 10, capped), shape("b", 10, capped));
            layout(root, 100, 30);
            near(20, root.children().get(0).bounds().width());
            near(20, root.children().get(1).bounds().width());
            near(switch(justify) {case CENTER -> 25; case END -> 50; default -> 0;}, root.children().get(0).bounds().x());
            near(switch(justify) {case CENTER -> 55; case END, BETWEEN -> 80; default -> 30;}, root.children().get(1).bounds().x());
        }
    }

    @Test void unsatisfiableMinimumsOverflowWithoutNegativeSizes() {
        var min = UiStyle.builder().minWidth(40).shrink(1).build();
        var root = mount(UiNodeType.ROW, UiStyle.builder().justify(UiJustify.END).build(),
                shape("a", 100, min), shape("b", 80, min));
        layout(root, 10, 20);
        near(40, root.children().get(0).bounds().width());
        near(40, root.children().get(1).bounds().width());
        near(0, root.children().get(0).bounds().x());
        near(40, root.children().get(1).bounds().x());
    }

    @Test void nestedScratchGrowthPreservesOuterAllocationsAndCache() {
        var children = new UiNodeSpec[80];
        for (int i = 0; i < children.length; i++) children[i] = shape("leaf" + i, 1, UiStyle.builder().grow(1).build());
        var nested = node("nested", UiNodeType.ROW, UiStyle.builder().grow(1).build(), Map.of(), children);
        var root = mount(UiNodeType.ROW, UiStyle.DEFAULT, nested, shape("after", 20, UiStyle.builder().grow(1).build()));
        var engine = layout(root, 200, 30);
        near(130, root.children().get(0).bounds().width());
        near(70, root.children().get(1).bounds().width());
        near(130, root.children().get(1).bounds().x());
        near(130, root.children().get(0).children().getLast().bounds().right());
        engine.layout(root, null, 0, 0, 200, 30);
        assertEquals(0, engine.measuredNodes());
        assertEquals(0, engine.assignedNodes());
    }

    @Test void extremeWeightImbalanceStillDistributesToSurvivor() {
        var flex = new UiFlexAllocation();
        int mark = flex.open(2);
        flex.set(mark, 1, 1e30, 2);
        flex.set(mark + 1, 1, 1e-30, 100);
        near(0, flex.solve(mark, 2, 20));
        near(3, flex.size(mark));
        near(19, flex.size(mark + 1));
        flex.close(mark);
    }

    @Test void emptyAndInvalidAllocationDoNotPoisonScratch() {
        var flex = new UiFlexAllocation();
        int mark = flex.open(0);
        near(50, flex.solve(mark, 0, 50));
        flex.close(mark);
        mark = flex.open(1);
        int slot = mark;
        assertThrows(IllegalArgumentException.class, () -> flex.set(slot, 1, Double.NaN, 1));
        flex.close(mark);
        assertEquals(0, flex.open(2));
        flex.set(0, 1, 1, 3);
        flex.set(1, 1, 1, 3);
        near(4, flex.solve(0, 2, 10));
        near(4, flex.size(0));
        near(4, flex.size(1));
        flex.close(0);
    }

    @Test void randomizedAgainstIndependentBisectionOracle() {
        var random = new Random(0x35);
        var flex = new UiFlexAllocation();
        for (int iteration = 0; iteration < 2000; iteration++) {
            int n = 1 + random.nextInt(64);
            boolean grow = random.nextBoolean();
            double amount = random.nextDouble() * 1000;
            double[] basis = new double[n], weights = new double[n], caps = new double[n];
            double hi = 0;
            int mark = flex.open(n);
            for (int i = 0; i < n; i++) {
                basis[i] = random.nextInt(100);
                weights[i] = random.nextInt(20) * .25;
                caps[i] = grow ? random.nextInt(100) : Math.min(basis[i], random.nextInt(100));
                flex.set(mark + i, (float) basis[i], weights[i], caps[i]);
                if (weights[i] > 0) hi = Math.max(hi, caps[i] / weights[i]);
            }
            double lo = 0;
            for (int j = 0; j < 80; j++) {
                double mid = (lo + hi) / 2;
                double sum = 0;
                for (int i = 0; i < n; i++) sum += Math.min(caps[i], weights[i] * mid);
                if (sum < amount) lo = mid; else hi = mid;
            }
            double expectedLeft = amount;
            for (int i = 0; i < n; i++) expectedLeft -= Math.min(caps[i], weights[i] * hi);
            float free = flex.solve(mark, n, grow ? amount : -amount);
            near(grow ? Math.max(0, expectedLeft) : 0, free);
            for (int i = 0; i < n; i++) near(basis[i] + (grow ? 1 : -1) * Math.min(caps[i], weights[i] * hi), flex.size(mark + i));
            flex.close(mark);
        }
    }

    @Test void longFreezeChainIsBoundedAndExact() {
        int n = 4096;
        var flex = new UiFlexAllocation();
        int mark = flex.open(n);
        for (int i = 0; i < n; i++) flex.set(mark + i, 0, 1, i + 1);
        double amount = n * (n + 1.0) / 2 - 1000;
        near(0, flex.solve(mark, n, amount));
        double total = 0;
        for (int i = 0; i < n; i++) {
            total += flex.size(mark + i);
            assertTrue(flex.size(mark + i) <= i + 1);
        }
        assertTrue(Math.abs(total - amount) < 1);
        flex.close(mark);
    }
}
