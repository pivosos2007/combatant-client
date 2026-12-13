/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiVirtualCollectionSourceTest {
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("counter", UiScriptDataStore.Kind.LONG),
            new UiScriptDataStore.Field("estimate", UiScriptDataStore.Kind.FLOAT),
            new UiScriptDataStore.Field("unused", UiScriptDataStore.Kind.INT),
            new UiScriptDataStore.Field("optional", UiScriptDataStore.Kind.VALUE));
    private static final UiStyle SCROLL = UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build();
    private static final long EXACT = 9007199254740993L;

    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, List<UiNodeSpec> children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.EMPTY, style, "", null, Map.of(), Map.of(), children);
    }

    private static UiNodeSpec tree(UiVirtualViewport.Window ticket) {
        var rows = new ArrayList<UiNodeSpec>();
        if (ticket != null) for (int i = 0; i < ticket.size(); i++) {
            rows.add(spec(ticket.keyAt(i), UiNodeType.PANEL, UiStyle.DEFAULT, List.of()));
        }
        return spec("root", UiNodeType.PANEL, UiStyle.DEFAULT,
                List.of(spec("list", UiNodeType.SCROLL, SCROLL, rows)));
    }

    private static final class Fixture implements AutoCloseable {
        final OwnerScope root = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        final OwnerScope producer = new OwnerScope(UiVirtualCollectionSourceTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        final OwnerScope document = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        final UiRuntime runtime = new UiRuntime();
        final UiScriptSources.Registration registration;
        final UiVirtualViewport viewport;
        final UiVirtualWindowBinding window;
        final UiVirtualCollectionSource.Binding binding;
        int described;
        boolean badIndex;

        Fixture() { this(false); }

        Fixture(boolean availability) {
            new UiScriptSources().start(root);
            registration = UiScriptSources.register(producer, SCHEMA);
            try (var update = registration.begin(0)) {
                update.setValue(0, new long[]{EXACT, EXACT + 1, EXACT + 2, EXACT + 3, EXACT + 4, EXACT + 5});
                update.setLong(1, EXACT);
                update.setFloat(2, 20);
                update.setInt(3, 42);
                update.setNull(4);
                update.commit();
            }
            runtime.setTree(tree(null));
            var owner = runtime.root().children().getFirst();
            owner.setBounds(new UiBounds(0, 0, 100, 40));
            viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[0], new float[0], 0, false, 40);
            window = new UiVirtualWindowBinding(runtime, owner, 0);
            var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[]{1, 4}, new int[]{2}, snapshot -> {
                described++;
                List<?> values = snapshot.orderedCollection(0);
                String[] keys = new String[values.size()];
                float[] estimates = new float[keys.length];
                Arrays.fill(estimates, snapshot.getFloat(2));
                for (int i = 0; i < keys.length; i++) keys[i] = "row:" + values.get(i);
                if (badIndex) return new UiVirtualCollectionSource.Index(new String[0], estimates, 0, false);
                BitSet disabled = null;
                if (availability) {
                    // The counter is a subscribed source field and denotes the first enabled value.
                    disabled = new BitSet();
                    long firstEnabled = snapshot.getLong(1);
                    for (int i = 0; i < keys.length; i++) {
                        long value = ((Number) values.get(i)).longValue();
                        if (value > firstEnabled && value < EXACT + 5 || value < firstEnabled) disabled.set(i);
                    }
                }
                return new UiVirtualCollectionSource.Index(keys, estimates, 0, true, disabled);
            });
            binding = definition.bind(document, window);
        }

        UiScriptDataStore.Update update() { return registration.begin(registration.view().snapshot().revision()); }

        UiVirtualViewport.Window sample() {
            assertTrue(binding.synchronize());
            return window.sample();
        }

        void commit(UiVirtualViewport.Window ticket) {
            window.publish(ticket, tree(ticket));
            assertEquals("", runtime.diagnostics().counters().lastError());
            binding.observePublication();
            assertEquals(ticket.generation(), viewport.generation());
        }

        @Override public void close() {
            try { binding.close(); }
            finally {
                try { window.release(); runtime.releaseDocument(); }
                finally { document.close(); producer.close(); root.close(); }
            }
        }
    }

    @Test void sourceEligibilitySkipsOffWindowRowsAndPublishesAtomically() {
        try (var f = new Fixture(true)) {
            var initial = f.sample();
            f.commit(initial);
            var owner = f.runtime.root().children().getFirst();
            String first = "row:" + EXACT, disabled = "row:" + (EXACT + 1), last = "row:" + (EXACT + 5);
            assertTrue(f.viewport.itemEnabled(first));
            assertFalse(f.viewport.itemEnabled(disabled));
            assertTrue(f.viewport.itemEnabled(last));
            assertFalse(f.runtime.requestVirtualFocus(owner, "row:" + (EXACT + 3)));
            assertEquals(0f, owner.state().scrollY());
            assertEquals(UiVirtualViewport.SelectionResult.DISABLED, f.viewport.select(f.viewport.selection(), disabled));
            assertEquals(UiVirtualViewport.SelectionResult.APPLIED, f.viewport.select(f.viewport.selection(), first));
            assertTrue(f.runtime.setVirtualKeyboardNavigation(owner, true));
            f.runtime.input().focus(owner.children().getFirst());
            assertTrue(f.runtime.input().keyDown(f.runtime.root(), new UiKeyboardEvent(InputKeys.DOWN, InputKeys.DOWN, 0)));
            assertSame(owner, f.runtime.input().state().focusedNode());
            var target = f.sample();
            f.commit(target);
            assertEquals(last, f.runtime.input().state().focusedNode().key());
            assertEquals(first, f.viewport.selection().key());

            var receipt = f.viewport.selection();
            try (var update = f.update()) { update.setLong(1, EXACT + 1); update.commit(); }
            var next = f.sample();
            assertTrue(f.viewport.itemEnabled(first));
            assertFalse(f.viewport.itemEnabled(disabled));
            assertEquals(UiVirtualViewport.SelectionResult.STALE, f.viewport.select(receipt, last));
            f.commit(next);
            assertFalse(f.viewport.itemEnabled(first));
            assertTrue(f.viewport.itemEnabled(disabled));
            assertEquals(first, f.viewport.selection().key()); // controlled model is never coerced
            assertEquals(UiVirtualViewport.SelectionResult.STALE, f.viewport.select(receipt, last));
            assertEquals(disabled, f.viewport.navigationKey(f.viewport.selection(), null, UiVirtualViewport.Navigation.FIRST));
        }
    }

    @Test void availabilityMaskIsDetachedValidatedAndSupportsEmptyNavigation() {
        var index = new combatant.client.render.engine.renderer.ui.runtime.core.UiState().virtualViewport(false);
        var mask = new BitSet();
        mask.set(0);
        mask.set(2);
        String[] keys = {"a", "b", "c"};
        float[] extents = {10, 10, 10};
        long generation = index.replace(keys, extents, 0, false, 10, mask);
        mask.clear();
        var receipt = index.selection();
        assertFalse(index.itemEnabled("a"));
        assertTrue(index.itemEnabled("b"));
        assertEquals("b", index.navigationKey(receipt, null, UiVirtualViewport.Navigation.FIRST));
        assertEquals("b", index.navigationKey(receipt, null, UiVirtualViewport.Navigation.LAST));
        assertEquals("b", index.navigationKey(receipt, "b", UiVirtualViewport.Navigation.PREVIOUS));
        assertEquals("b", index.navigationKey(receipt, "b", UiVirtualViewport.Navigation.NEXT));
        assertNull(index.navigationKey(receipt, "a", UiVirtualViewport.Navigation.PREVIOUS));
        assertNull(index.navigationKey(receipt, "c", UiVirtualViewport.Navigation.NEXT));
        assertEquals(UiVirtualViewport.SelectionResult.DISABLED, index.select(receipt, "c"));
        mask.set(3);
        assertThrows(IllegalArgumentException.class, () -> index.replace(keys, extents, 0, false, 10, mask));
        assertEquals(generation, index.generation());
        assertSame(receipt, index.selection());
        mask.clear();
        mask.set(0, 3);
        index.replace(keys, extents, 0, false, 10, mask);
        assertNull(index.navigationKey(index.selection(), null, UiVirtualViewport.Navigation.FIRST));
        assertNull(index.navigationKey(index.selection(), null, UiVirtualViewport.Navigation.LAST));
        index.replace(keys, extents, 0, false, 10);
        assertTrue(index.itemEnabled("a"));
    }

    @Test void typedKeyFactoryProjectsAvailabilityFromFullAuthoritativeSnapshot() {
        try (var f = new Fixture()) {
            var keys = new UiVirtualCollectionKeys("test");
            var snapshot = f.registration.view().snapshot();
            var factory = keys.indexFactory(0, (row, source) -> row, (row, source) -> source.getFloat(2),
                    0, false, (row, source) -> ((Number) row).longValue() == source.getLong(1));
            var index = factory.describe(snapshot);
            assertEquals(6, index.keys().length);
            assertEquals(keys.key(EXACT + 5), index.keys()[5]);
            assertEquals(5, index.disabled().cardinality());
            assertFalse(index.disabled().get(0));
            assertTrue(index.disabled().get(5));
            assertNull(keys.indexFactory(0, (row, source) -> row, (row, source) -> 20, 0, false)
                    .describe(snapshot).disabled());
        }
    }

    @Test void onlyWindowAndSelectedContextCrossTypedProjection() {
        try (var f = new Fixture()) {
            var ticket = f.sample();
            assertEquals(2, ticket.size());
            var projection = f.binding.project(ticket);
            assertEquals(List.of(EXACT, EXACT + 1), projection.get("rows"));
            assertTrue(projection.get("rows") instanceof UiScriptValueVector.ListView view && view.isPackedArray());
            assertEquals(EXACT, projection.getLong(1));
            assertTrue(projection.isNull(4));
            assertFalse(projection.isPresent(2));
            assertFalse(projection.isPresent(3));
            assertSame(projection, f.binding.project(ticket));
            assertSame(ticket, f.sample());
            assertEquals(1, f.described);
            f.commit(ticket);
            assertSame(projection, f.binding.project(ticket));
        }
    }

    @Test void unrelatedFieldsDoNotStageOrReproject() {
        try (var f = new Fixture()) {
            var ticket = f.sample();
            var first = f.binding.project(ticket);
            f.commit(ticket);
            try (var update = f.update()) { update.setInt(3, 100); update.commit(); }
            assertSame(ticket, f.sample());
            assertSame(first, f.binding.project(ticket));
            assertEquals(1, f.described);
            assertEquals(0, f.viewport.pendingGeneration());
            try (var update = f.update()) { update.setLong(1, EXACT + 10); update.remove(4); update.commit(); }
            var next = f.sample();
            assertNotSame(ticket, next);
            assertEquals(ticket.generation(), f.viewport.generation());
            var projection = f.binding.project(next);
            assertEquals(EXACT + 10, projection.getLong(1));
            assertFalse(projection.isPresent(4));
            assertEquals(EXACT, first.getLong(1));
            f.commit(next);
            assertEquals(2, f.described);
        }
    }

    @Test void supersessionAndRejectionRetainCommittedSourceNotNewestPayload() {
        try (var f = new Fixture()) {
            var initial = f.sample();
            f.commit(initial);
            try (var update = f.update()) { update.setValue(0, new long[]{7, 8, 9}); update.commit(); }
            var rejected = f.sample();
            assertEquals(List.of(7L, 8L), f.binding.project(rejected).get("rows"));
            try (var update = f.update()) { update.setValue(0, new long[]{10, 11, 12}); update.commit(); }
            var newest = f.sample();
            assertFalse(f.binding.hasSnapshot(rejected));
            assertFalse(f.window.reject(rejected));
            assertEquals(List.of(10L, 11L), f.binding.project(newest).get("rows"));
            assertTrue(f.window.reject(newest));
            f.binding.observePublication();
            var fallback = f.sample();
            assertEquals(initial.generation(), fallback.generation());
            assertFalse(f.binding.hasSnapshot(newest));
            assertEquals(List.of(EXACT, EXACT + 1), f.binding.project(fallback).get("rows"));
            assertEquals(3, f.described);
        }
    }

    @Test void invalidNewRevisionCancelsOlderCandidateAndDoesNotSpin() {
        try (var f = new Fixture()) {
            var first = f.sample();
            f.commit(first);
            try (var update = f.update()) { update.setFloat(2, 10); update.commit(); }
            var pending = f.sample();
            f.badIndex = true;
            try (var update = f.update()) { update.setFloat(2, 5); update.commit(); }
            assertThrows(IllegalArgumentException.class, f.binding::synchronize);
            assertEquals(0, f.viewport.pendingGeneration());
            assertFalse(f.binding.hasSnapshot(pending));
            var fallback = f.sample();
            assertEquals(first.generation(), fallback.generation());
            assertEquals(3, f.described);
            assertEquals(List.of(EXACT, EXACT + 1), f.binding.project(fallback).get("rows"));
            f.badIndex = false;
            try (var update = f.update()) { update.setFloat(2, 8); update.commit(); }
            assertEquals(5, f.sample().size());
            assertEquals(4, f.described);
        }
    }

    @Test void retirementCancelsPendingAndReleasesBothSourceGenerations() {
        try (var f = new Fixture()) {
            var first = f.sample();
            var projection = f.binding.project(first);
            f.commit(first);
            try (var update = f.update()) { update.setFloat(2, 10); update.commit(); }
            var pending = f.sample();
            f.producer.close();
            assertFalse(f.binding.synchronize());
            assertEquals(0, f.viewport.pendingGeneration());
            assertEquals(first.generation(), f.viewport.generation());
            assertFalse(f.binding.hasSnapshot(first));
            assertFalse(f.binding.hasSnapshot(pending));
            assertEquals(List.of(EXACT, EXACT + 1), projection.get("rows"));
            assertEquals(2, f.runtime.root().children().getFirst().children().size());
        }
    }

    @Test void clearedViewportRetiresSourceLeaseWithoutMutatingNewIndex() {
        try (var f = new Fixture()) {
            var first = f.sample();
            f.commit(first);
            try (var update = f.update()) { update.setFloat(2, 10); update.commit(); }
            var pending = f.sample();
            var owner = f.runtime.root().children().getFirst();
            owner.state().clearVirtualViewport();
            var replacement = owner.state().virtualViewport(false);
            replacement.replace(new String[0], new float[0], 0, false, 40);
            assertFalse(f.binding.synchronize());
            assertFalse(f.binding.hasSnapshot(first));
            assertFalse(f.binding.hasSnapshot(pending));
            assertSame(replacement, owner.state().existingVirtualViewport());
        }
    }

    @Test void projectedPrimitiveRangeKeepsRawBitsAndDoesNotExposeBackingStorage() {
        var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("items", UiScriptDataStore.Kind.VALUE));
        try (var source = new UiScriptDataStore(schema); var target = new UiScriptDataStore(schema)) {
            double nan = Double.longBitsToDouble(0x7ff8000000000033L);
            double[] values = {1, -0.0, nan, 7};
            try (var update = source.begin(0)) { update.setValue(0, values); update.commit(); }
            values[1] = 4;
            try (var update = target.begin(0)) { update.copyProjectedWindow(source.snapshot(), 0, 1, 3); update.commit(); }
            List<?> window = target.snapshot().orderedCollection(0);
            assertEquals(2, window.size());
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits((Double) window.get(0)));
            assertEquals(Double.doubleToRawLongBits(nan), Double.doubleToRawLongBits((Double) window.get(1)));
            assertThrows(UnsupportedOperationException.class, window::clear);
            assertEquals(4, source.snapshot().orderedCollection(0).size());
        }
    }
}
