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
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridPlacement;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTemplate;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack.*;
import static org.junit.jupiter.api.Assertions.*;

class UiGridSpanLayoutTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, Map<String, Object> props,
                                   UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec leaf(String key, float w, float h, UiStyle style) {
        return spec(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", w, "intrinsicHeight", h));
    }

    private static UiStyle place(int r, int c, int rs, int cs) {
        return UiStyle.builder().gridPlacement(new UiGridPlacement(r, c, rs, cs)).build();
    }

    private static UiNodeSpec grid(String key, UiStyle style, UiNodeSpec... children) {
        return spec(key, UiNodeType.PANEL, style, Map.of(), children);
    }

    private static UiNode mount(UiNodeSpec doc) { return new UiReconciler().reconcile(null, doc); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode root, int index) { return root.children().get(index); }

    private static void box(UiNode node, float x, float y, float w, float h) {
        var b = node.bounds();
        assertEquals(x, b.x(), .001f);
        assertEquals(y, b.y(), .001f);
        assertEquals(w, b.width(), .001f);
        assertEquals(h, b.height(), .001f);
    }

    @Test void explicitRectangleReservesAllCellsBeforeAutoPlacement() {
        var template = new UiGridTemplate(List.of(fixed(10), fixed(20), fixed(30)),
                List.of(fixed(10), fixed(20), fixed(30)));
        var style = UiStyle.builder().grid(template).gap(2).align(UiAlign.STRETCH).build();
        var root = mount(grid("root", style,
                leaf("auto0", 1, 1, UiStyle.DEFAULT), leaf("auto1", 1, 1, UiStyle.DEFAULT),
                leaf("span", 1, 1, place(0, 0, 2, 2)),
                leaf("auto2", 1, 1, place(-1, -1, 1, 2))));
        engine().layout(root, null, 0, 0, 100, 100);
        box(child(root, 0), 34, 0, 30, 10);
        box(child(root, 1), 34, 12, 30, 20);
        box(child(root, 2), 0, 0, 32, 32);
        box(child(root, 3), 0, 34, 32, 30);
    }

    @Test void partiallyPinnedSpansReserveBeforeUnpinnedItems() {
        var template = new UiGridTemplate(List.of(fixed(10), fixed(10), fixed(10)),
                List.of(fixed(10), fixed(10), fixed(10), fixed(10)));
        var style = UiStyle.builder().grid(template).align(UiAlign.STRETCH).build();
        var root = mount(grid("root", style,
                leaf("auto", 1, 1, UiStyle.DEFAULT),
                leaf("column", 1, 1, place(-1, 1, 2, 2)),
                leaf("row", 1, 1, place(0, -1, 2, 1)),
                leaf("explicit", 1, 1, place(0, 0, 1, 1))));
        engine().layout(root, null, 0, 0, 100, 100);
        box(child(root, 0), 20, 0, 10, 10);
        box(child(root, 1), 10, 20, 20, 20);
        box(child(root, 2), 10, 0, 10, 20);
        box(child(root, 3), 0, 0, 10, 10);
    }

    @Test void nestedContributionRangesSurviveArenaGrowthAndRecycleCleanly() {
        var arena = new UiGridPlacementArena();
        int outer = arena.open(2, true);
        arena.storeContribution(outer, 0, 81);
        int nonSpanning = arena.open(4096, false);
        int inner = arena.open(4096, true);
        arena.storeContribution(inner, 0, 42);
        assertEquals(42f, arena.takeContribution(inner, 0), 0f);
        arena.close(inner);
        arena.close(nonSpanning);
        assertEquals(81f, arena.takeContribution(outer, 0), 0f);
        assertEquals(0f, arena.takeContribution(outer, 0), 0f);
        arena.storeContribution(outer, 1, 99);
        arena.close(outer);
        int recycled = arena.open(2, true);
        assertEquals(0f, arena.takeContribution(recycled, 1), 0f);
        arena.close(recycled);
    }

    @Test void intrinsicSpansUseSingleTrackFloorsThenDistributeDeficit() {
        var template = new UiGridTemplate(List.of(minmax(10, 20), AUTO, fixed(10)), List.of(AUTO, AUTO));
        var style = UiStyle.builder().grid(template).gap(2).align(UiAlign.STRETCH)
                .widthPolicy(UiSizingPolicy.FIT).heightPolicy(UiSizingPolicy.FIT).build();
        var root = mount(grid("root", style,
                leaf("span", 80, 52, place(0, 0, 2, 2)),
                leaf("single", 1, 20, place(0, 2, 1, 1))));
        engine().layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        box(root, 0, 0, 92, 52);
        box(child(root, 0), 0, 0, 80, 52);
        box(child(root, 1), 82, 0, 10, 35);
    }

    @Test void betweenGapAndRelativeSizingUseCombinedCell() {
        var template = new UiGridTemplate(List.of(fixed(20), fixed(20), fixed(20)), List.of(fixed(20), fixed(20)));
        var style = UiStyle.builder().grid(template).gap(2).align(UiAlign.STRETCH).justify(UiJustify.BETWEEN).build();
        var item = UiStyle.builder(place(0, 0, 2, 2)).relativeSizing(UiRelativeSizing.size(.5f, .5f)).build();
        var root = mount(grid("root", style, leaf("span", 1, 1, item)));
        engine().layout(root, null, 0, 0, 100, 100);
        box(child(root, 0), 0, 0, 30, 21);
    }

    @Test void retainedSpanChangeRepositionsOtherItemsWithoutReplacingNodes() {
        var template = new UiGridTemplate(List.of(fixed(20), fixed(20), fixed(20)), List.of(fixed(10), fixed(10)));
        var style = UiStyle.builder().grid(template).align(UiAlign.STRETCH).build();
        var rec = new UiReconciler(); var layout = engine();
        var other = leaf("other", 1, 1, UiStyle.DEFAULT);
        var root = rec.reconcile(null, grid("root", style, leaf("first", 1, 1, place(0, 0, 1, 1)), other));
        layout.layout(root, null, 0, 0, 100, 40);
        var retained = child(root, 1);
        box(retained, 20, 0, 20, 10);
        root = rec.reconcile(root, grid("root", style, leaf("first", 1, 1, place(0, 0, 1, 2)), other));
        layout.layout(root, null, 0, 0, 100, 40);
        assertSame(retained, child(root, 1));
        box(child(root, 0), 0, 0, 40, 10);
        box(retained, 40, 0, 20, 10);
        layout.layout(root, null, 0, 0, 100, 40);
        assertEquals(0, layout.measuredNodes());
        assertEquals(0, layout.assignedNodes());
    }

    @Test void overlapAndAreaLimitRejectBeforeTrackAllocationAndScratchRecovers() {
        assertThrows(IllegalArgumentException.class, () -> new UiGridPlacement(0, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiGridPlacement(65_535, 0, 2, 1));
        var template = new UiGridTemplate(List.of(fixed(10), fixed(10)), List.of(fixed(10), fixed(10)));
        var style = UiStyle.builder().grid(template).align(UiAlign.STRETCH).build();
        var layout = engine();
        assertThrows(IllegalArgumentException.class, () -> layout.layout(mount(grid("root", style,
                leaf("span", 1, 1, place(0, 0, 2, 2)), leaf("collision", 1, 1, place(1, 1, 1, 1)))), null, 0, 0, 100, 100));
        var large = UiStyle.builder().grid(new UiGridTemplate(Collections.nCopies(1025, AUTO), List.of())).build();
        assertThrows(IllegalArgumentException.class, () -> layout.layout(mount(grid("root", large,
                leaf("huge", 1, 1, place(0, 0, 1024, 1025)))), null, 0, 0, 100, 100));
        var valid = mount(grid("root", style, leaf("span", 1, 1, place(0, 0, 2, 2))));
        layout.layout(valid, null, 0, 0, 100, 100);
        box(child(valid, 0), 0, 0, 20, 20);
    }

    @Test void fractionalIntrinsicFloorsAndDefiniteFractionBudgetStayDistinct() {
        var arena = new UiGridAllocation();
        int mark = arena.open(3);
        arena.prepare(mark, fixed(10), true, false);
        arena.prepare(mark + 1, fr(1), true, false);
        arena.prepare(mark + 2, fr(2), true, false);
        arena.contributeSpan(mark, 3, 200, 2);
        assertEquals(104, arena.solve(mark, 3, 104, 2, true), .001f);
        assertEquals(30, arena.size(mark + 1), .001f);
        assertEquals(60, arena.size(mark + 2), .001f);
        arena.close(mark);
        mark = arena.open(3);
        arena.prepare(mark, fixed(10), false, false);
        arena.prepare(mark + 1, fr(1), false, false);
        arena.prepare(mark + 2, fr(2), false, false);
        arena.contributeSpan(mark, 3, 104, 2);
        assertEquals(104, arena.solve(mark, 3, Float.POSITIVE_INFINITY, 2, false), .001f);
        assertEquals(45, arena.size(mark + 1), .001f);
        assertEquals(45, arena.size(mark + 2), .001f);
        arena.close(mark);
    }

    @Test void cappedSpanSolverMatchesIndependentWaterFillReference() {
        var arena = new UiGridAllocation();
        var random = new Random(4401);
        for (int trial = 0; trial < 400; trial++) {
            int n = 2 + random.nextInt(20), mark = arena.open(n);
            float[] floor = new float[n], cap = new float[n];
            float gap = random.nextInt(6), target = random.nextInt(1000);
            double base = gap * (n - 1);
            for (int i = 0; i < n; i++) {
                floor[i] = random.nextInt(30);
                cap[i] = random.nextInt(4) == 0 ? Float.POSITIVE_INFINITY : floor[i] + random.nextInt(50);
                arena.prepare(mark + i, minmax(floor[i], cap[i]), false, false);
                base += floor[i];
            }
            double lo = 0, hi = Math.max(0, target - base);
            for (int step = 0; step < 60; step++) {
                double mid = (lo + hi) * .5, sum = base;
                for (int i = 0; i < n; i++) sum += Math.min(cap[i] - floor[i], mid);
                if (sum < target) lo = mid; else hi = mid;
            }
            arena.contributeSpan(mark, n, target, gap);
            for (int i = 0; i < n; i++) {
                assertEquals((float) Math.min(cap[i], floor[i] + hi), arena.size(mark + i), .001f);
            }
            arena.close(mark);
        }
    }
}
