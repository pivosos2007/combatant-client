/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiVirtualNaturalMeasurementTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.EMPTY, style,
                "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec root(boolean horizontal, UiNodeSpec... children) {
        return spec("list", UiNodeType.SCROLL, UiStyle.builder().padding(10)
                .overflow(horizontal ? UiOverflow.SCROLL_X : UiOverflow.SCROLL_Y).build(), children);
    }

    private static UiNodeSpec row(String key, float height) {
        return spec(key, UiNodeType.PANEL, UiStyle.DEFAULT,
                spec("body", UiNodeType.SHAPE, UiStyle.builder().width(10).height(height).build()));
    }

    private static long publish(UiVirtualViewport index, int count, float extent, float gap, float viewport) {
        String[] keys = new String[count];
        float[] extents = new float[count];
        Arrays.fill(extents, extent);
        for (int i = 0; i < count; i++) keys[i] = "row:" + i;
        return index.replace(keys, extents, gap, false, viewport);
    }

    @Test void batchPreservesSeparateCurrentAndTargetAnchorsAndPublishesOneRevision() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        long generation = index.replace(new String[]{"a", "b", "c", "d", "e"},
                new float[]{10, 20, 30, 40, 50}, 2, false, 10);
        state.setCurrentScroll(0, 15);
        state.setTargetScroll(0, 75);
        long revision = index.geometryRevision();
        assertTrue(index.measureBatch(generation, new int[]{0, 2, 4}, new float[]{30, 10, 70}, 3, 10));
        assertEquals(35f, state.scrollY());
        assertEquals(75f, state.targetScrollY());
        assertEquals(178.0, index.contentExtent());
        assertEquals(revision + 1, index.geometryRevision());
        assertTrue(index.measuredAt(0));
        assertFalse(index.measuredAt(1));
        assertTrue(index.measureBatch(generation, new int[]{0, 1}, new float[]{30, 20}, 2, 10));
        assertTrue(index.measuredAt(1));
        assertEquals(revision + 1, index.geometryRevision());
        assertEquals(generation, index.generation());
    }

    @Test void admissionUsesFinalTreeNotIntermediateExtentAndInvalidBatchDoesNotPartiallyWrite() {
        var state = new UiState();
        var index = state.virtualViewport(true);
        long generation = index.replace(new String[]{"a", "b"}, new float[]{8_000_000, 8_000_000}, 0, false, 100);
        state.setScroll(8_000_050, 0);
        // Applying the first increase on its own would exceed MAX_CONTENT_EXTENT.
        assertTrue(index.measureBatch(generation, new int[]{0, 1}, new float[]{12_000_000, 4_000_000}, 2, 100));
        assertEquals(16_000_000.0, index.contentExtent());
        assertEquals(12_000_050f, state.scrollX());
        long revision = index.geometryRevision();
        assertThrows(IllegalArgumentException.class, () -> index.measureBatch(generation,
                new int[]{0, 1}, new float[]{10_000_000, 7_000_000}, 2, 100));
        assertThrows(IllegalArgumentException.class, () -> index.measureBatch(generation,
                new int[]{0, 1}, new float[]{5, Float.NaN}, 2, 100));
        assertThrows(IllegalArgumentException.class, () -> index.measureBatch(generation,
                new int[]{0, 0}, new float[]{1, 2}, 2, 100));
        assertThrows(IllegalArgumentException.class, () -> index.measureBatch(generation,
                new int[]{0, 2}, new float[]{1, 2}, 2, 100));
        assertEquals(12_000_000f, index.extentAt(0));
        assertEquals(4_000_000f, index.extentAt(1));
        assertEquals(12_000_050f, state.scrollX());
        assertEquals(revision, index.geometryRevision());
        assertFalse(index.measureBatch(generation - 1, null, null, 0, -1));
    }

    @Test void contextEpochInvalidatesMeasurementsButPreservesExtentEstimatesAndGeneration() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        long generation = publish(index, 4, 20, 0, 40);
        index.setNaturalMeasurement(true);
        assertTrue(index.beginMeasurementContext(80, 1, 2, null));
        assertTrue(index.measureBatch(generation, new int[]{0, 3}, new float[]{30, 60}, 2, 40));
        long revision = index.geometryRevision();
        assertFalse(index.beginMeasurementContext(80, 1, 2, null));
        assertTrue(index.measuredAt(3));
        assertTrue(index.beginMeasurementContext(120, 1, 2, null));
        assertFalse(index.measuredAt(0));
        assertFalse(index.measuredAt(3));
        assertEquals(60f, index.extentAt(3));
        assertEquals(revision, index.geometryRevision());
        assertEquals(generation, index.generation());
        assertTrue(index.measureBatch(generation, new int[]{0}, new float[]{30}, 1, 40));
        assertTrue(index.beginMeasurementContext(120, 2, 2, null));
        assertFalse(index.measuredAt(0));
        assertTrue(index.measureBatch(generation, new int[]{0}, new float[]{30}, 1, 40));
        assertTrue(index.beginMeasurementContext(120, 2, 3, null));
        assertFalse(index.measuredAt(0));
        assertTrue(index.measureBatch(generation, new int[]{0}, new float[]{30}, 1, 40));
        index.replace(new String[]{"row:3", "row:0"}, new float[]{22, 23}, 0, true, 40);
        assertEquals(22f, index.extentAt(0));
        assertFalse(index.measuredAt(0));
        assertEquals(30f, index.extentAt(1));
        assertTrue(index.measuredAt(1));
    }

    @Test void verticalLayoutMeasuresNaturalHeightsBeforePositioningAndRetainsScrollOnlyMeasurements() {
        var reconciler = new UiReconciler();
        var engine = new UiLayoutEngine(new UiTextRenderer());
        var root = reconciler.reconcile(null, root(false));
        var index = root.state().virtualViewport(false);
        publish(index, 10, 20, 2, 80);
        index.setNaturalMeasurement(true);
        root.state().setCurrentScroll(0, 45);
        root.state().setTargetScroll(0, 70);
        var ticket = index.requestWindow(80, 20);
        var children = new ArrayList<UiNodeSpec>();
        for (int i = ticket.first(); i < ticket.end(); i++) {
            children.add(row("row:" + i, switch (i) { case 1 -> 40; case 2 -> 30; case 3 -> 10; default -> 20; }));
        }
        root = reconciler.reconcile(root, root(false, children.toArray(UiNodeSpec[]::new)));
        long revision = index.geometryRevision();
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(65f, root.state().scrollY());
        assertEquals(100f, root.state().targetScrollY());
        assertEquals(238f, root.state().contentHeight());
        assertEquals(revision + 1, index.geometryRevision());
        assertEquals(new UiBounds(10, -33, 80, 40), root.children().get(0).bounds());
        assertEquals(new UiBounds(10, 9, 80, 30), root.children().get(1).bounds());
        assertEquals(new UiBounds(10, 41, 80, 10), root.children().get(2).bounds());
        assertFalse(index.measuredAt(0));
        assertTrue(index.measuredAt(2));
        assertTrue(root.measureDirty()); // Ancestor measure cache consumed estimates this pass.
        engine.layout(root, null, 0, 0, 100, 100);
        assertFalse(root.measureDirty());
        root.state().setCurrentScroll(0, 66);
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(0, engine.measuredNodes());
        assertEquals(new UiBounds(10, 8, 80, 30), root.children().get(1).bounds());
        assertEquals(revision + 1, index.geometryRevision());
    }

    @Test void crossResizeChangesNestedAspectHeightAndRetiresOffWindowMeasurements() {
        var reconciler = new UiReconciler();
        var engine = new UiLayoutEngine(new UiTextRenderer());
        var root = reconciler.reconcile(null, root(false));
        var index = root.state().virtualViewport(false);
        long generation = publish(index, 10, 20, 0, 40);
        index.setNaturalMeasurement(true);
        index.requestWindow(40, 0);
        var aspect = spec("row:0", UiNodeType.PANEL, UiStyle.DEFAULT,
                spec("body", UiNodeType.SHAPE, UiStyle.builder().relativeSizing(UiRelativeSizing.size(1, Float.NaN))
                        .aspectRatio(2).build()));
        root = reconciler.reconcile(root, root(false, aspect));
        engine.layout(root, null, 0, 0, 100, 60);
        assertEquals(40f, index.extentAt(0));
        assertTrue(index.measure(generation, "row:5", 50, 40));
        assertTrue(index.measuredAt(5));
        engine.layout(root, null, 0, 0, 140, 60);
        assertEquals(60f, index.extentAt(0));
        assertEquals(new UiBounds(10, 10, 120, 60), root.children().getFirst().bounds());
        assertTrue(index.measuredAt(0));
        assertFalse(index.measuredAt(5));
        assertEquals(50f, index.extentAt(5));
    }

    @Test void horizontalNaturalWidthAndZeroExtentFloorUseSameBatchPath() {
        var reconciler = new UiReconciler();
        var engine = new UiLayoutEngine(new UiTextRenderer());
        var root = reconciler.reconcile(null, root(true));
        var index = root.state().virtualViewport(true);
        publish(index, 3, 20, 2, 80);
        index.setNaturalMeasurement(true);
        index.requestWindow(80, 0);
        var first = spec("row:0", UiNodeType.PANEL, UiStyle.DEFAULT,
                spec("body", UiNodeType.SHAPE, UiStyle.builder().width(35).height(10).build()));
        var second = spec("row:1", UiNodeType.PANEL, UiStyle.DEFAULT);
        root = reconciler.reconcile(root, root(true, first, second));
        engine.layout(root, null, 0, 0, 100, 60);
        assertEquals(35f, index.extentAt(0));
        assertEquals(UiVirtualViewport.MIN_ITEM_EXTENT, index.extentAt(1));
        assertEquals(new UiBounds(10, 10, 35, 40), root.children().getFirst().bounds());
        assertEquals(new UiBounds(47, 10, UiVirtualViewport.MIN_ITEM_EXTENT, 40), root.children().get(1).bounds());
        assertFalse(index.measuredAt(2));
    }

    @Test void fixedModeRemainsDefaultAndCanBeRestoredWithoutRebuildingTheCollection() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        long generation = publish(index, 10, 20, 0, 40);
        assertFalse(index.naturalMeasurement());
        index.setNaturalMeasurement(true);
        index.beginMeasurementContext(80, 1, 1, null);
        index.measureBatch(generation, new int[]{0}, new float[]{35}, 1, 40);
        index.setNaturalMeasurement(false);
        assertFalse(index.naturalMeasurement());
        assertEquals(35f, index.extentAt(0));
        assertFalse(index.measuredAt(0));
        assertEquals(generation, index.generation());
    }
}
