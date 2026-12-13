/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.input.UiHitTester;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiVirtualWindowTest {
    private static UiNodeSpec row(String key) {
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.PANEL, UiProps.EMPTY,
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiNodeSpec root(boolean horizontal, List<UiNodeSpec> children) {
        return UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().padding(10).overflow(horizontal ? UiOverflow.SCROLL_X : UiOverflow.SCROLL_Y).build(),
                "", null, Map.of(), Map.of(), children);
    }

    private static List<UiNodeSpec> rows(UiVirtualViewport.Window window) {
        var result = new ArrayList<UiNodeSpec>(window.size());
        for (int i = 0; i < window.size(); i++) result.add(row(window.keyAt(i)));
        return result;
    }

    private static long publish(UiVirtualViewport viewport, int count, float extent, float gap, float available) {
        String[] keys = new String[count];
        float[] sizes = new float[count];
        Arrays.fill(sizes, extent);
        for (int i = 0; i < count; i++) keys[i] = "row:" + i;
        return viewport.replace(keys, sizes, gap, false, available);
    }

    @Test void requestIsCachedAndDetachedUntilRangeOrGenerationChanges() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        assertThrows(IllegalStateException.class, () -> index.requestWindow(20, 0));
        publish(index, 20, 10, 0, 20);
        var first = index.requestWindow(20, 0);
        assertTrue(index.windowLayout());
        assertEquals(2, first.size());
        assertEquals("row:0", first.keyAt(0));
        assertSame(first, index.requestWindow(20, 0));
        assertTrue(index.acceptsWindow(first, rows(first), 20, 0));
        assertFalse(index.acceptsWindow(first, List.of(row("row:1"), row("row:0")), 20, 0));
        state.setScroll(0, 20);
        assertFalse(index.acceptsWindow(first, rows(first), 20, 0));
        var second = index.requestWindow(20, 0);
        assertEquals(2, second.first());
        state.setScroll(0, 0);
        var third = index.requestWindow(20, 0);
        assertNotSame(first, third);
        assertFalse(index.acceptsWindow(first, rows(first), 20, 0));
        String[] keys = new String[20];
        float[] sizes = new float[20];
        Arrays.fill(sizes, 10);
        for (int i = 0; i < keys.length; i++) keys[i] = "row:" + i;
        assertThrows(IllegalStateException.class, () -> index.replace(keys, sizes, 0, false, 20));
        long staged = index.stageReplacement(keys, sizes, 0, false);
        assertFalse(index.acceptsWindow(third, rows(third), 20, 0));
        assertEquals(staged, index.requestWindow(20, 0).generation());
        assertEquals("row:0", first.keyAt(0));
    }

    @Test void overscanAdmissionDoesNotDiscardVisibleRows() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        publish(index, 20_000, 1, 0, 100);
        state.setScroll(0, 10_000);
        var window = index.requestWindow(100, 20_000);
        assertEquals(UiVirtualViewport.MAX_WINDOW_ITEMS, window.size());
        assertTrue(window.first() <= 10_000);
        assertTrue(window.end() >= 10_100);
        assertThrows(IllegalStateException.class, () -> index.requestWindow(9_000, 0));
        assertSame(window, index.requestWindow(100, 20_000));
    }

    @Test void verticalRowsUseIndexOffsetsAndOnlyMaterializedNodes() {
        var reconciler = new UiReconciler();
        var engine = new UiLayoutEngine(new UiTextRenderer());
        var root = reconciler.reconcile(null, root(false, List.of()));
        var index = root.state().virtualViewport(false);
        publish(index, 1000, 20, 5, 80);
        root.state().setScroll(0, 100);
        var window = index.requestWindow(80, 0);
        assertEquals(4, window.first());
        assertEquals(8, window.end());
        root = reconciler.reconcile(root, root(false, rows(window)));
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(4, root.children().size());
        assertEquals(24_995f, root.state().contentHeight());
        assertEquals(new UiBounds(10, 10, 80, 20), root.children().get(0).bounds());
        assertEquals(new UiBounds(10, 85, 80, 20), root.children().get(3).bounds());
        assertSame(root.children().get(0), new UiHitTester().hitTest(root, 20, 20).node());
        UiNode retained = root.children().get(1);
        UiNode removed = root.children().get(0);
        root.state().setScroll(0, 125);
        var next = index.requestWindow(80, 0);
        root = reconciler.reconcile(root, root(false, rows(next)));
        engine.layout(root, null, 0, 0, 100, 100);
        assertSame(retained, root.children().get(0));
        assertFalse(removed.isInputEligible(root));
        assertEquals(10f, retained.bounds().y());
    }

    @Test void horizontalAndVariableMeasuredExtentsUseTheSameIndex() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, root(true, List.of()));
        var index = root.state().virtualViewport(true);
        long generation = index.replace(new String[]{"a", "b", "c", "d"}, new float[]{30, 40, 50, 60}, 5, false, 80);
        root.state().setScroll(45, 0);
        var window = index.requestWindow(80, 0);
        root = reconciler.reconcile(root, root(true, rows(window)));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        engine.layout(root, null, 0, 0, 100, 60);
        assertEquals(new UiBounds(0, 10, 40, 40), root.children().get(0).bounds());
        assertEquals(new UiBounds(45, 10, 50, 40), root.children().get(1).bounds());
        assertTrue(index.measure(generation, "a", 50, 80));
        assertEquals(65f, root.state().scrollX());
        engine.layout(root, null, 0, 0, 100, 60);
        assertEquals(new UiBounds(0, 10, 40, 40), root.children().get(0).bounds());
        assertEquals(215f, root.state().contentWidth());
    }

    @Test void oldWindowRemainsPositionedAtItsOwnKeysDuringAsyncReplacement() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, root(false, List.of()));
        var index = root.state().virtualViewport(false);
        publish(index, 100, 20, 0, 80);
        var old = index.requestWindow(80, 0);
        root = reconciler.reconcile(root, root(false, rows(old)));
        var engine = new UiLayoutEngine(new UiTextRenderer());
        engine.layout(root, null, 0, 0, 100, 100);
        root.state().setScroll(0, 500);
        engine.layout(root, null, 0, 0, 100, 100);
        assertEquals(-490f, root.children().get(0).bounds().y());
        assertFalse(index.acceptsWindow(old, rows(old), 80, 0));
        assertSame(root, new UiHitTester().hitTest(root, 20, 20).node());
    }

    @Test void runtimeRejectsForeignAndRetiredOwnersBeforeTreeCommit() {
        var runtime = new UiRuntime();
        var foreign = new UiRuntime();
        try {
            runtime.setTree(root(false, List.of()));
            foreign.setTree(root(false, List.of()));
            runtime.layout(null, 0, 0, 100, 100);
            var owner = runtime.root();
            publish(owner.state().virtualViewport(false), 100, 20, 0, 80);
            var ticket = runtime.requestVirtualWindow(owner, 0);
            var children = rows(ticket);
            assertTrue(runtime.acceptsVirtualWindow(owner, ticket, children, 0));
            assertFalse(foreign.acceptsVirtualWindow(owner, ticket, children, 0));
            runtime.setTree(root(false, children));
            runtime.layout(null, 0, 0, 100, 100);
            assertSame(owner, runtime.root());
            assertEquals(4, owner.children().size());
            runtime.setTree(row("different"));
            assertFalse(runtime.acceptsVirtualWindow(owner, ticket, children, 0));
            assertThrows(IllegalStateException.class, () -> runtime.requestVirtualWindow(owner, 0));
        } finally {
            runtime.releaseDocument();
            foreign.releaseDocument();
        }
    }

    private static UiNode focusFixture(UiRuntime runtime) {
        runtime.setTree(root(false, List.of()));
        runtime.layout(null, 0, 0, 100, 100);
        var owner = runtime.root();
        publish(owner.state().virtualViewport(false), 100, 20, 0, 80);
        commitWindow(runtime, owner);
        return owner;
    }

    private static void commitWindow(UiRuntime runtime, UiNode owner) {
        var ticket = runtime.requestVirtualWindow(owner, 0);
        runtime.setVirtualTree(owner, ticket, root(false, rows(ticket)), 0);
        runtime.layout(null, 0, 0, 100, 100);
    }

    @Test void explicitOffWindowFocusTransfersOnlyAfterCommittedWindow() {
        var runtime = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            runtime.input().focus(owner.children().getFirst());
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            assertSame(owner, runtime.input().state().focusedNode());
            assertTrue(owner.state().focusVisible());
            assertTrue(owner.children().stream().noneMatch(n -> n.key().equals("row:40")));
            commitWindow(runtime, owner);
            var focused = runtime.input().state().focusedNode();
            assertNotNull(focused);
            assertEquals("row:40", focused.key());
            assertSame(owner, focused.parent());
            assertTrue(focused.state().focusVisible());
            assertNull(runtime.input().state().pressedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void laterNavigationSupersedesAndOrdinaryScrollDoesNotRestoreOldIntent() {
        var runtime = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            assertTrue(runtime.requestVirtualFocus(owner, "row:60"));
            commitWindow(runtime, owner);
            assertEquals("row:60", runtime.input().state().focusedNode().key());
            var index = owner.state().existingVirtualViewport();
            assertTrue(index.scrollToKey("row:40", UiVirtualViewport.Alignment.START, 80, true));
            commitWindow(runtime, owner);
            assertNull(runtime.input().state().focusedNode());
            assertTrue(index.scrollToKey("row:60", UiVirtualViewport.Alignment.START, 80, true));
            commitWindow(runtime, owner);
            assertNull(runtime.input().state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void explicitCancellationAndNewFocusPreventDeferredTransfer() {
        var runtime = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            runtime.cancelVirtualFocus();
            commitWindow(runtime, owner);
            assertSame(owner, runtime.input().state().focusedNode());
            assertTrue(runtime.requestVirtualFocus(owner, "row:60"));
            runtime.input().focus(null);
            commitWindow(runtime, owner);
            assertNull(runtime.input().state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void changedSourceGenerationCannotCompleteOldFocusRequest() {
        var runtime = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            var index = owner.state().existingVirtualViewport();
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            String[] keys = new String[100];
            float[] sizes = new float[100];
            Arrays.fill(sizes, 20);
            for (int i = 0; i < keys.length; i++) keys[i] = "row:" + i;
            long generation = index.stageReplacement(keys, sizes, 0, false);
            assertFalse(runtime.requestVirtualFocus(owner, "row:40"));
            // Make a fresh request after the candidate has retired, then replace again.
            assertTrue(index.cancelReplacement(generation));
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            long next = index.stageReplacement(keys, sizes, 0, false);
            commitWindow(runtime, owner);
            assertEquals(next, index.generation());
            assertSame(owner, runtime.input().state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void directRowFocusAndForeignOwnerAdmission() {
        var runtime = new UiRuntime();
        var foreign = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            var other = focusFixture(foreign);
            assertFalse(runtime.requestVirtualFocus(other, "row:0"));
            assertFalse(runtime.requestVirtualFocus(owner, "unknown"));
            assertTrue(runtime.requestVirtualFocus(owner, "row:1"));
            assertSame(owner.children().get(1), runtime.input().state().focusedNode());
            assertTrue(runtime.input().state().focusedNode().state().focusVisible());
            owner.children().getFirst().state().setDisabled(true);
            assertFalse(runtime.requestVirtualFocus(owner, "row:0"));
            assertSame(owner.children().get(1), runtime.input().state().focusedNode());
        } finally {
            runtime.releaseDocument();
            foreign.releaseDocument();
        }
    }

    @Test void releaseInputRetiresPendingVirtualFocus() {
        var runtime = new UiRuntime();
        try {
            var owner = focusFixture(runtime);
            assertTrue(runtime.requestVirtualFocus(owner, "row:40"));
            runtime.releaseInput();
            assertFalse(runtime.requestVirtualFocus(owner, "row:40"));
            commitWindow(runtime, owner);
            assertNull(runtime.input().state().focusedNode());
        } finally { runtime.releaseDocument(); }
    }

    @Test void clearingIndexRetiresRequestsAndRestoresOrdinaryLayout() {
        var state = new UiState();
        var index = state.virtualViewport(false);
        publish(index, 10, 20, 0, 50);
        var ticket = index.requestWindow(50, 0);
        state.clearVirtualViewport();
        assertFalse(index.windowLayout());
        assertFalse(index.acceptsWindow(ticket, rows(ticket), 50, 0));
        assertThrows(IllegalStateException.class, () -> index.requestWindow(50, 0));
    }
}
