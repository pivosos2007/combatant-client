/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.input.UiScrollbarMetrics;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport.Alignment.*;
import static org.junit.jupiter.api.Assertions.*;

class UiVirtualViewportTest {
    private static String[] keys(String... keys) { return keys; }
    private static float[] extents(float... sizes) { return sizes; }

    private static void range(long range, int first, int end) {
        assertEquals(first, UiVirtualViewport.first(range));
        assertEquals(end, UiVirtualViewport.end(range));
    }

    @Test void variableExtentsAndHalfOpenRangesExcludeGaps() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        index.replace(keys("a", "b", "c"), extents(10, 20, 30), 2, false, 5);
        assertEquals(64.0, index.contentExtent());
        assertEquals(0.0, index.startOf(0));
        assertEquals(12.0, index.startOf(1));
        assertEquals(34.0, index.startOf(2));
        assertEquals(64.0, index.startOf(3));
        range(index.rangeAt(0, 10, 0), 0, 1);
        range(index.rangeAt(10, 2, 0), 1, 1);
        range(index.rangeAt(11, 1, 1), 1, 2);
        range(index.rangeAt(10, 1, 0), 1, 1);
        range(index.rangeAt(12, 22, 0), 1, 2);
        range(index.rangeAt(13, 0, 0), 1, 1);
        range(index.rangeAt(20, 10, 15), 0, 3);
        range(index.rangeAt(999, 5, 0), 2, 3);
        range(index.rangeAt(-5, 5, 0), 0, 1);
        range(index.rangeAt(64, 0, 0), 3, 3);
        assertThrows(IllegalArgumentException.class, () -> index.visibleRange(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> index.visibleRange(1, Float.NaN));
    }

    @Test void replacementPreservesCurrentAndTargetAnchorsSeparately() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        index.replace(keys("a", "b", "c", "d"), extents(10, 20, 30, 40), 2, false, 10);
        state.setCurrentScroll(9, 16);
        state.setTargetScroll(17, 40);
        index.replace(keys("x", "c", "b", "d"), extents(5, 30, 20, 40), 2, true, 10);
        assertEquals(43f, state.scrollY());
        assertEquals(13f, state.targetScrollY());
        assertEquals(9f, state.scrollX());
        assertEquals(17f, state.targetScrollX());
        assertEquals(2, index.indexOf("b"));
        assertEquals("c", index.keyAt(1));
    }

    @Test void removedAnchorChoosesSurvivingOldSuccessorThenPredecessor() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        index.replace(keys("a", "b", "c", "d"), extents(10, 20, 30, 40), 2, false, 5);
        state.setCurrentScroll(0, 16);
        state.setTargetScroll(0, 75);
        index.replace(keys("x", "a", "c"), extents(7, 10, 30), 2, true, 5);
        assertEquals(21f, state.scrollY());
        assertEquals(21f, state.targetScrollY());
        index.replace(keys("new"), extents(100), 0, false, 5);
        assertEquals(21f, state.scrollY());
        index.replace(keys(), extents(), 0, false, 5);
        assertEquals(0f, state.scrollY());
        assertEquals(0f, state.targetScrollY());
        range(index.visibleRange(5, 20), 0, 0);
    }

    @Test void measurementUpdatesPreserveAnchorsAndRetainOnlyCompatibleSizes() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        long generation = index.replace(keys("a", "b", "c", "d"), extents(10, 20, 30, 40), 2, false, 10);
        state.setCurrentScroll(0, 16);
        state.setTargetScroll(0, 40);
        assertTrue(index.measure(generation, "a", 20, 10));
        assertEquals(26f, state.scrollY());
        assertEquals(50f, state.targetScrollY());
        assertTrue(index.measure(generation, "b", 5, 10));
        assertEquals(26f, state.scrollY());
        assertEquals(35f, state.targetScrollY());
        assertEquals(20f, index.extentAt(0));
        assertTrue(index.measuredAt(0));
        long next = index.replace(keys("b", "a", "c", "d"), extents(10, 10, 30, 40), 2, true, 10);
        assertEquals(5f, index.extentAt(0));
        assertEquals(20f, index.extentAt(1));
        assertTrue(index.measuredAt(1));
        assertFalse(index.measure(generation, "a", 999, 10));
        assertFalse(index.measure(next, "missing", 999, 10));
        assertEquals(20f, index.extentAt(1));
        index.replace(keys("b", "a", "c", "d"), extents(12, 14, 30, 40), 2, false, 10);
        assertEquals(12f, index.extentAt(0));
        assertEquals(14f, index.extentAt(1));
        assertFalse(index.measuredAt(0));
    }

    @Test void scrollToKeyUsesIndexedOffsetsAndLeavesOtherAxisUntouched() {
        var state = new UiState();
        var index = state.virtualViewport(true);
        index.replace(keys("a", "b", "c"), extents(10, 20, 30), 2, false, 10);
        state.setCurrentScroll(0, 8);
        state.setTargetScroll(0, 13);
        assertTrue(index.scrollToKey("b", CENTER, 10, false));
        assertEquals(0f, state.scrollX());
        assertEquals(17f, state.targetScrollX());
        assertTrue(index.scrollToKey("b", NEAREST, 10, false));
        assertEquals(17f, state.targetScrollX());
        assertTrue(index.scrollToKey("c", END, 10, true));
        assertEquals(54f, state.scrollX());
        assertEquals(54f, state.targetScrollX());
        assertEquals(8f, state.scrollY());
        assertEquals(13f, state.targetScrollY());
        assertTrue(index.scrollToKey("a", START, 10, true));
        assertEquals(0f, state.scrollX());
        assertFalse(index.scrollToKey("missing", START, 10, true));
        assertEquals(0f, state.scrollX());
    }

    @Test void ephemeralSelectionAndNavigationUseFullIndexNotWindow() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        index.replace(keys("a", "b", "c", "d"), extents(20, 20, 20, 20), 0, false, 20);
        var firstWindow = index.requestWindow(20, 0);
        assertEquals(1, firstWindow.size());
        assertEquals("a", firstWindow.keyAt(0));
        var empty = index.selection();
        assertSame(empty, index.selection());
        assertNull(empty.key());
        assertEquals(UiVirtualViewport.SelectionResult.APPLIED, index.select(empty, "d"));
        var selected = index.selection();
        assertEquals("d", selected.key());
        assertEquals(empty.revision() + 1, selected.revision());
        assertEquals(UiVirtualViewport.SelectionResult.STALE, index.select(empty, "b"));
        assertEquals(UiVirtualViewport.SelectionResult.UNKNOWN_KEY, index.select(selected, "missing"));
        assertEquals(UiVirtualViewport.SelectionResult.UNCHANGED, index.select(selected, "d"));
        assertSame(selected, index.selection());
        assertEquals("b", index.navigationKey(selected, "a", UiVirtualViewport.Navigation.NEXT));
        assertEquals("d", index.navigationKey(selected, "d", UiVirtualViewport.Navigation.NEXT));
        assertEquals("a", index.navigationKey(selected, "a", UiVirtualViewport.Navigation.PREVIOUS));
        assertEquals("d", index.navigationKey(selected, null, UiVirtualViewport.Navigation.PREVIOUS));
        assertEquals("a", index.navigationKey(selected, null, UiVirtualViewport.Navigation.NEXT));
        assertNull(index.navigationKey(selected, "missing", UiVirtualViewport.Navigation.NEXT));
        assertEquals(0f, state.scrollY());
        assertSame(firstWindow, index.requestWindow(20, 0));
        assertTrue(index.scrollToKey("d", START, 20, true));
        assertEquals("d", index.requestWindow(20, 0).keyAt(0));
        assertSame(selected, index.selection());
        assertTrue(index.measure(index.generation(), "d", 25, 20));
        assertSame(selected, index.selection());
        assertEquals(UiVirtualViewport.SelectionResult.APPLIED, index.select(selected, null));
        assertNull(index.selection().key());
    }

    @Test void inactiveReplacementKeepsSurvivingKeyAndInvalidatesReceipts() {
        var index = new UiState().virtualViewport(false);
        assertThrows(IllegalStateException.class, index::selection);
        index.replace(keys("a", "b", "c"), extents(10, 10, 10), 0, false, 10);
        assertEquals(UiVirtualViewport.SelectionResult.APPLIED, index.select(index.selection(), "b"));
        var before = index.selection();
        index.replace(keys("c", "b", "a"), extents(10, 10, 10), 0, true, 10);
        var reordered = index.selection();
        assertEquals("b", reordered.key());
        assertEquals(before.revision(), reordered.revision());
        assertNotEquals(before.generation(), reordered.generation());
        assertEquals(UiVirtualViewport.SelectionResult.STALE, index.select(before, null));
        assertNull(index.navigationKey(before, "b", UiVirtualViewport.Navigation.NEXT));
        assertEquals("a", index.navigationKey(reordered, "b", UiVirtualViewport.Navigation.NEXT));
        index.replace(keys("c", "a"), extents(10, 10), 0, false, 10);
        assertNull(index.selection().key());
        assertEquals(reordered.revision() + 1, index.selection().revision());
        index.replace(keys("b"), extents(10), 0, false, 10);
        assertNull(index.selection().key());
    }

    private static UiNodeSpec selectionWindowRoot(List<UiNodeSpec> rows) {
        return UiNodeSpec.fromDetachedSnapshot("selection", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(),
                "", null, Map.of(), Map.of(), rows);
    }

    private static void publishSelectionWindow(UiRuntime runtime, UiNode owner) {
        var ticket = runtime.requestVirtualWindow(owner, 0);
        var rows = new java.util.ArrayList<UiNodeSpec>(ticket.size());
        for (int i = 0; i < ticket.size(); i++) {
            rows.add(UiNodeSpec.fromDetachedSnapshot(ticket.keyAt(i), UiNodeType.PANEL, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        }
        runtime.setVirtualTree(owner, ticket, selectionWindowRoot(rows), 0);
        runtime.layout(null, 0, 0, 100, 20);
    }

    @Test void stagedSelectionMembershipChangesOnlyAtActualWindowCommit() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(selectionWindowRoot(List.of()));
            runtime.layout(null, 0, 0, 100, 20);
            var owner = runtime.root();
            var index = owner.state().virtualViewport(false);
            index.replace(keys("a", "b", "c"), extents(20, 20, 20), 0, false, 20);
            publishSelectionWindow(runtime, owner);
            assertEquals(UiVirtualViewport.SelectionResult.APPLIED, index.select(index.selection(), "c"));
            var selected = index.selection();
            long cancelled = index.stageReplacement(keys("a", "b"), extents(20, 20), 0, false);
            assertSame(selected, index.selection());
            assertEquals(UiVirtualViewport.SelectionResult.STALE, index.select(selected, "a"));
            assertNull(index.navigationKey(selected, null, UiVirtualViewport.Navigation.FIRST));
            assertTrue(index.cancelReplacement(cancelled));
            assertSame(selected, index.selection());
            assertEquals(UiVirtualViewport.SelectionResult.UNCHANGED, index.select(selected, "c"));
            long reordered = index.stageReplacement(keys("c", "a", "b"), extents(20, 20, 20), 0, false);
            publishSelectionWindow(runtime, owner);
            var current = index.selection();
            assertEquals(reordered, current.generation());
            assertEquals("c", current.key());
            assertEquals(selected.revision(), current.revision());
            assertEquals(UiVirtualViewport.SelectionResult.STALE, index.select(selected, null));
            long removed = index.stageReplacement(keys("a", "b"), extents(20, 20), 0, false);
            assertSame(current, index.selection());
            publishSelectionWindow(runtime, owner);
            assertEquals(removed, index.selection().generation());
            assertNull(index.selection().key());
            assertEquals(current.revision() + 1, index.selection().revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void selectionReceiptsCannotCrossOwnersOrSurviveViewportRetirement() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        var other = new UiState().virtualViewport(false);
        index.replace(keys("a"), extents(10), 0, false, 10);
        other.replace(keys("a"), extents(10), 0, false, 10);
        var old = index.selection();
        assertEquals(old.generation(), other.selection().generation());
        assertEquals(old.revision(), other.selection().revision());
        assertEquals(UiVirtualViewport.SelectionResult.STALE, other.select(old, "a"));
        assertNull(other.navigationKey(old, null, UiVirtualViewport.Navigation.FIRST));
        assertEquals(UiVirtualViewport.SelectionResult.APPLIED, index.select(old, "a"));
        var selected = index.selection();
        state.clearVirtualViewport();
        assertThrows(IllegalStateException.class, index::selection);
        assertEquals(UiVirtualViewport.SelectionResult.STALE, index.select(selected, null));
        var replacement = state.virtualViewport(false);
        replacement.replace(keys("a"), extents(10), 0, false, 10);
        assertNull(replacement.selection().key());
        assertEquals(UiVirtualViewport.SelectionResult.STALE, replacement.select(selected, "a"));
        replacement.replace(keys(), extents(), 0, false, 10);
        assertNull(replacement.navigationKey(replacement.selection(), null, UiVirtualViewport.Navigation.LAST));
    }

    @Test void snapshotsAreDetachedAndInvalidChangesDoNotPublish() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        var keys = keys("a", "b");
        var sizes = extents(20, 30);
        long generation = index.replace(keys, sizes, 5, false, 10);
        long revision = index.geometryRevision();
        keys[0] = "mutated";
        sizes[0] = 900;
        state.setScroll(0, 10);
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys("a", "a"), extents(1, 2), 0, false, 10));
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys("a"), extents(0), 0, false, 10));
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys("a"), extents(1), -1, false, 10));
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys("a"), extents(1, 2), 0, false, 10));
        assertThrows(IllegalArgumentException.class, () -> index.measure(generation, "a", Float.NaN, 10));
        assertEquals(generation, index.generation());
        assertEquals(revision, index.geometryRevision());
        assertEquals(55.0, index.contentExtent());
        assertEquals(10f, state.scrollY());
        assertEquals("a", index.keyAt(0));
        assertEquals(20f, index.extentAt(0));
        assertEquals(-1, index.indexOf("mutated"));
    }

    @Test void pressureLimitsRejectOversizedUpdateWithoutCorruptingPrefixTree() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        long generation = index.replace(keys("a", "b"), extents(8_388_608, 8_388_608), 0, false, 100);
        long revision = index.geometryRevision();
        assertThrows(IllegalArgumentException.class, () -> index.measure(generation, "a", 8_388_609, 100));
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys("a", "b"),
                extents(8_388_608, 8_388_608), 1, false, 100));
        assertEquals(UiVirtualViewport.MAX_CONTENT_EXTENT, index.contentExtent());
        assertEquals(8_388_608.0, index.startOf(1));
        assertEquals(revision, index.geometryRevision());
        assertFalse(index.measuredAt(0));
        range(index.rangeAt(8_388_608, 100, 0), 1, 2);
    }

    @Test void sameGeometryDoesNotInvalidateRevisionAndClearReleasesOldHandle() {
        var state = new UiState();
        state.setContentSize(100, 30);
        assertNull(state.existingVirtualViewport());
        var index = state.virtualViewport(false);
        assertEquals(30f, state.contentHeight());
        long first = index.replace(keys("a"), extents(100), 0, false, 10);
        long revision = index.geometryRevision();
        assertTrue(index.measure(first, "a", 100, 10));
        assertTrue(index.measuredAt(0));
        long next = index.replace(keys("a"), extents(200), 0, true, 10);
        assertNotEquals(first, next);
        assertEquals(revision, index.geometryRevision());
        assertEquals(100f, state.contentHeight());
        assertSame(index, state.virtualViewport(false));
        assertThrows(IllegalStateException.class, () -> state.virtualViewport(true));
        state.clearVirtualViewport();
        assertEquals(30f, state.contentHeight());
        assertNull(state.existingVirtualViewport());
        assertEquals(0, index.size());
        assertThrows(IllegalStateException.class, () -> index.visibleRange(10, 0));
        assertNotSame(index, state.virtualViewport(true));
    }

    @Test void firstSnapshotPreservesExistingAbsoluteScrollAndPublishesEmptyExtent() {
        var state = new UiState();
        state.setContentSize(100, 500);
        state.setCurrentScroll(0, 40);
        state.setTargetScroll(0, 100);
        var index = state.virtualViewport(false);
        index.replace(keys("a", "b"), extents(100, 100), 0, false, 50);
        assertEquals(40f, state.scrollY());
        assertEquals(100f, state.targetScrollY());
        state.clearVirtualViewport();
        var empty = state.virtualViewport(false);
        empty.replace(keys(), extents(), 0, false, 50);
        assertEquals(0f, state.contentHeight());
        assertEquals(0f, state.scrollY());
        assertEquals(0f, state.targetScrollY());
        assertEquals(1L, empty.geometryRevision());
    }

    @Test void retainedOwnerFeedsExistingWheelAndScrollbarWithFullExtent() {
        var rec = new UiReconciler();
        var style = UiStyle.builder().padding(10).overflow(UiOverflow.SCROLL_Y).build();
        var props = UiProps.fromDetachedSnapshot(Map.of("scrollbar", true, "wheelStep", 1, "smoothScroll", false));
        var spec = UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, props, style, "", null,
                Map.of(), Map.of(), List.of());
        var root = rec.reconcile(null, spec);
        root.setBounds(new UiBounds(0, 0, 100, 100));
        root.state().setContentSize(80, 20);
        var index = root.state().virtualViewport(false);
        index.replace(keys("a", "b", "c"), extents(100, 100, 100), 0, false, 80);
        assertEquals(220f, UiScrollRuntime.maxScrollY(root));
        var metrics = UiScrollbarMetrics.resolve(root);
        assertNotNull(metrics);
        assertEquals(220f, metrics.maxScroll());
        assertSame(root, UiScrollRuntime.routeWheel(root, root, 0, 150, 100));
        assertTrue(UiScrollRuntime.tick(root, 1_000_000L));
        assertEquals(150f, root.state().scrollY());
        range(index.visibleRange(80, 0), 1, 3);
        var changed = UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, props,
                UiStyle.builder(style).opacity(.5f).build(), "", null, Map.of(), Map.of(), List.of());
        var retained = rec.reconcile(root, changed);
        assertSame(root, retained);
        assertSame(index, retained.state().existingVirtualViewport());
        retained.state().setContentSize(70, 5);
        assertEquals(300f, retained.state().contentHeight());
        assertEquals(70f, retained.state().contentWidth());
    }

    @Test void randomRangeAndIncrementalPrefixResultsMatchLinearReference() {
        var random = new Random(0x005A14);
        var state = new UiState();
        var index = state.virtualViewport(false);
        for (int trial = 0; trial < 80; trial++) {
            int n = 1 + random.nextInt(128);
            String[] keys = new String[n];
            float[] sizes = new float[n];
            float gap = random.nextInt(12) * .25f;
            for (int i = 0; i < n; i++) {
                keys[i] = "key:" + i;
                sizes[i] = (1 + random.nextInt(400)) * .25f;
            }
            long generation = index.replace(keys, sizes, gap, false, 20);
            for (int step = 0; step < 100; step++) {
                int item = random.nextInt(n);
                sizes[item] = (1 + random.nextInt(400)) * .25f;
                assertTrue(index.measure(generation, keys[item], sizes[item], 20));
                double total = 0.0;
                for (int i = 0; i < n; i++) {
                    assertEquals(total, index.startOf(i), 1e-10);
                    total += sizes[i] + (i + 1 < n ? gap : 0);
                }
                assertEquals(total, index.contentExtent(), 1e-10);
                float viewport = (1 + random.nextInt(300)) * .25f;
                float overscan = random.nextInt(40) * .25f;
                double offset = random.nextDouble() * (total + 50) - 25;
                double scroll = Math.max(0, Math.min(Math.max(0, total - viewport), offset));
                double low = Math.max(0, scroll - overscan), high = Math.min(total, scroll + viewport + overscan);
                int first = 0, end = 0;
                double start = 0;
                for (int i = 0; i < n; i++) {
                    if (start + sizes[i] <= low) first = i + 1;
                    if (start < high) end = i + 1;
                    start += sizes[i] + gap;
                }
                range(index.rangeAt(offset, viewport, overscan), first, Math.max(first, end));
            }
        }
    }
}
