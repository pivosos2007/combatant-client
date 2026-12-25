/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CompositeListValueTest {
    private static final String A = "minecraft:stone";
    private static final String B = "minecraft:tnt";

    @Test
    void itemListPublishesImmutableOrderedSnapshots() throws Exception {
        var supplied = new LinkedHashSet<>(List.of("STONE", B));
        var model = new ItemIdSetValue("items", supplied);
        var initial = model.get();
        supplied.clear();
        assertEquals(List.of(A, B), List.copyOf(initial));
        assertThrows(UnsupportedOperationException.class, () -> initial.add("minecraft:dirt"));
        List<Long> revisions = new ArrayList<>();
        try (var ignored = model.subscribe(revisions::add)) {
            model.set(new LinkedHashSet<>(List.of(A, B)));
            assertSame(initial, model.get());
            model.set(new LinkedHashSet<>(List.of(B, A)));
            assertEquals(List.of(B, A), List.copyOf(model.get()));
            assertEquals(List.of(A, B), List.copyOf(initial));
            assertFalse(model.addId(" TNT "));
            assertTrue(model.removeId("STONE"));
            assertTrue(model.addId("STONE"));
            model.fromJson(List.of("tnt", "stone"));
            model.fromJson(List.of("stone"));
            assertEquals(List.of(1L, 2L, 3L, 4L), revisions);
            assertEquals(Set.of(A), model.get());
        }
    }

    @Test
    void itemListRejectsMalformedEntriesWithoutPartialMutationAndReportsWriteFailures() {
        var model = new ItemIdSetValue("items", new LinkedHashSet<>(List.of(A, B)));
        long revision = model.revision();
        assertEquals(combatant.client.config.model.LoadResult.Status.INVALID,
                model.fromJson(List.of(A, 17)).status());
        assertEquals(List.of(A, B), List.copyOf(model.get()));
        assertEquals(revision, model.revision());

        var failing = new ItemIdSetValue("failing_items", Set.of(A)) {
            @Override
            protected void writeValue(Set<String> next) {
                throw new IllegalStateException("sink down");
            }
        };
        try {
            var result = failing.set(Set.of(B));
            assertEquals(combatant.client.config.model.MutationResult.Outcome.FAILED, result.outcome());
            assertNotNull(result.incidentId());
            assertEquals(List.of(A), List.copyOf(failing.get()));
        } finally {
            combatant.client.runtime.error.ErrorHandler.unregister(failing);
        }
    }

    @Test
    void colorListWritesPublishOneCoherentRevision() throws Exception {
        var fallback = new RGBAColorValue("base", "#FF112233");
        var model = new ColorListValue("colors", Set.of(A), fallback);
        List<List<ColorListValue.Entry>> seen = new ArrayList<>();
        try (var ignored = model.subscribe(revision -> seen.add(model.entries()))) {
            model.setOverride(A, "#80123456");
            model.setOverride(A, "#80123456");
            var first = model.entries();
            model.replaceColorEntries(List.of(
                    new ColorListValue.ColorEntry(B, ColorValue.Semantic.parse("RNB#40112233", true)),
                    new ColorListValue.ColorEntry(A, null)));
            assertEquals(List.of(new ColorListValue.Entry(A, "#80123456")), first);
            assertEquals(List.of(B, A), List.copyOf(model.get()));
            assertFalse(model.hasOverride(A));
            assertEquals("#FF112233", model.hexFor(A));
            assertEquals("RNB#40112233", model.hexFor(B));
            var committedEntries = model.entries();
            var committed = model.editorSnapshot().entries();
            model.replaceColorEntries(committed);
            assertSame(committedEntries, model.entries());
            model.removeId(B);
            assertFalse(model.hasOverride(B));
            model.clearOverrides();
            assertEquals(3L, model.revision());
            assertEquals(List.of(new ColorListValue.Entry(A, null)), seen.getLast());
            assertEquals(3, seen.size());
            fallback.set("#FF445566");
            assertEquals("#FF445566", model.hexFor(A));
            assertEquals(3L, model.revision());
        }
    }

    @Test
    void invalidProposalDoesNotPartiallyWrite() {
        var model = new ColorListValue("colors", Set.of(A), new RGBColorValue("base", "#112233"));
        model.setOverride(A, "#ABCDEF");
        var before = model.entries();
        long revision = model.revision();
        // Alpha override is invalid for an RGB fallback; duplicate or malformed ids are invalid.
        assertEquals(combatant.client.config.model.MutationResult.Outcome.INVALID,
                model.replaceColorEntries(List.of(
                        new ColorListValue.ColorEntry(B, ColorValue.Semantic.parse("#80123456", true)),
                        new ColorListValue.ColorEntry(A, null))).outcome());
        assertEquals(combatant.client.config.model.MutationResult.Outcome.INVALID,
                model.replaceColorEntries(List.of(
                        new ColorListValue.ColorEntry("STONE", null), new ColorListValue.ColorEntry(A, null))).outcome());
        assertEquals(combatant.client.config.model.MutationResult.Outcome.INVALID,
                model.replaceColorEntries(List.of(
                        new ColorListValue.ColorEntry("minecraft:bad id", null))).outcome());
        assertSame(before, model.entries());
        assertEquals(revision, model.revision());
        assertThrows(UnsupportedOperationException.class, () -> model.get().clear());
    }

    @Test
    void persistenceAndRemovalNotifyAfterAllFieldsAreUpdated() throws Exception {
        var model = new ColorListValue("colors", Set.of(A), new RGBColorValue("base", "#112233"));
        List<List<ColorListValue.Entry>> seen = new ArrayList<>();
        try (var ignored = model.subscribe(revision -> seen.add(model.entries()))) {
            model.fromJson(List.of(Map.of("id", B, "color", "#ABCDEF"), A));
            model.fromJson(model.toJson());
            model.set(new LinkedHashSet<>(List.of(A)));
            model.addId(B);
            assertFalse(model.hasOverride(B));
            model.fromJson(Map.of(B, "#FFFFFF"));
            model.clearOverride(B);
            model.clearOverride(B);
            assertEquals(5L, model.revision());
            assertEquals(5, seen.size());
            assertEquals(List.of(new ColorListValue.Entry(A, null)), seen.get(1));
            assertEquals(List.of(new ColorListValue.Entry(B, null)), seen.getLast());
        }
    }
}
