/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.*;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand.*;
import static org.junit.jupiter.api.Assertions.*;

class UiColorListTransactionTest {
    private static final String A = "minecraft:stone", B = "minecraft:tnt";

    private static OwnerScope owner() {
        return new OwnerScope(UiColorListTransactionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { throw new AssertionError(phase, failure); });
    }

    private static ColorList proposal(ColorListEntry... entries) {
        return new ColorList(List.of(entries));
    }

    @Test void semanticSnapshotPreservesInheritanceAndLegacyChannelOrder() {
        var fallback = new RGBAColorValue("base", "#FF112233");
        var model = new ColorListValue("colors", new LinkedHashSet<>(List.of(A, B)), fallback);
        model.setOverride(A, "RGBA#12345680");
        var first = model.editorSnapshot();
        assertNotNull(first);
        assertSame(first, model.editorSnapshot());
        assertEquals(new ColorValue.Semantic(0x80123456, false), first.entries().getFirst().override());
        assertNull(first.entries().getLast().override());
        model.replaceColorEntries(first.entries());
        assertEquals("RGBA#12345680", model.hexFor(A));
        assertSame(first, model.editorSnapshot());
        assertEquals(1L, model.revision());
        fallback.set("RNB#40112233");
        var changed = model.editorSnapshot();
        assertNotSame(first, changed);
        assertSame(first.entries(), changed.entries());
        assertEquals(first.revision(), changed.revision());
        assertEquals(1L, changed.fallbackRevision());
        assertEquals(new ColorValue.Semantic(0x40112233, true), changed.fallback());
        assertEquals(new ColorValue.Semantic(0xFF112233, false), first.fallback());
        fallback.setSensitive(true);
        assertNull(model.editorSnapshot());
    }

    @Test void applyPublishesMembershipOrderAndOverridesTogetherAndNoopRetainsSnapshot() throws Exception {
        var fallback = new RGBAColorValue("base", "#FFFFFFFF");
        var model = new ColorListValue("colors", Set.of(A), fallback);
        var seen = new ArrayList<ColorListValue.EditorSnapshot>();
        try (var owner = owner(); var sub = model.subscribe(rev -> seen.add(model.editorSnapshot()))) {
            var binding = UiSettingBinding.openColorList(owner, model, () -> true, () -> true, (before, after) -> true);
            long id = binding.readCommands().bindingId();
            var initial = binding.readScriptCommands(true).value().committed();
            assertSame(initial, binding.readScriptCommands(false).value().display());
            var input = proposal(new ColorListEntry(" TNT ", new Color(0x40123456, true)), new ColorListEntry(A, null));
            assertEquals(COMMITTED, binding.execute(new Apply(id, 1, 0, input)).result());
            assertEquals(1L, model.revision());
            assertEquals(0L, fallback.revision());
            assertEquals(List.of(B, A), List.copyOf(model.get()));
            assertEquals("RNB#40123456", model.hexFor(B));
            assertFalse(model.hasOverride(A));
            assertEquals(1, seen.size());
            assertSame(seen.getFirst(), model.editorSnapshot());
            var projected = (Map<?, ?>) binding.readScriptCommands(true).value().committed();
            assertEquals(1L, projected.get("listRevision"));
            assertEquals(0L, projected.get("fallbackRevision"));
            var entries = (List<?>) projected.get("entries");
            assertEquals(Map.of("id", B, "override", Map.of("argb", 0x40123456, "rainbow", true)), entries.getFirst());
            assertNull(((Map<?, ?>) entries.getLast()).get("override"));
            assertEquals(COMMITTED, binding.execute(new Apply(id, 2, 1, input)).result());
            assertSame(projected, binding.readScriptCommands(true).value().display());
            assertEquals(1, seen.size());
            assertEquals(OUT_OF_ORDER, binding.execute(new Apply(id, 2, 1, input)).result());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 3, 1,
                    proposal(new ColorListEntry(A, null), new ColorListEntry(B, new Color(0x40123456, true))))).result());
            assertEquals(2L, model.revision());
            assertEquals(List.of(A, B), List.copyOf(model.get()));
            assertEquals("RNB#40123456", model.hexFor(B));
        }
    }

    @Test void fallbackAbaInvalidatesDraftAndOldApplyWithoutListMutation() {
        var fallback = new RGBColorValue("base", "#112233");
        var model = new ColorListValue("colors", Set.of(A), fallback);
        try (var owner = owner()) {
            var binding = UiSettingBinding.openColorList(owner, model, () -> true, () -> true, (a, b) -> true);
            long id = binding.readCommands().bindingId();
            var next = proposal(new ColorListEntry(B, new Color(0xFF445566, false)));
            assertEquals(BEGUN, binding.execute(new Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 2, 1, next)).result());
            assertEquals(0L, model.revision());
            assertTrue(binding.read().editing());
            fallback.set("#445566");
            fallback.set("#112233");
            assertEquals(2L, binding.read().revision());
            assertFalse(binding.read().editing());
            assertEquals(STALE, binding.execute(new Commit(id, 3, 1)).result());
            assertEquals(STALE, binding.execute(new Apply(id, 4, 0, next)).result());
            assertEquals(0L, model.revision());
            assertEquals(COMMITTED, binding.execute(new Apply(id, 5, 2, next)).result());
            assertEquals(1L, model.revision());
            assertEquals(3L, binding.read().revision());
            fallback.setSensitive(true);
            assertNull(binding.readScriptCommands(false));
            assertEquals(UNAVAILABLE, binding.execute(new Apply(id, 6, 3, next)).result());
            fallback.setSensitive(false);
            owner.close();
            fallback.set("#778899");
            assertNull(binding.read());
        }
    }

    @Test void invalidAndRevokedProposalsDoNotWriteAnyEntry() {
        var model = new ColorListValue("colors", Set.of(A), new RGBColorValue("base", "#112233"));
        var permitted = new AtomicBoolean(true);
        try (var owner = owner()) {
            var binding = UiSettingBinding.openColorList(owner, model, () -> true, () -> true, (before, after) -> {
                assertThrows(UnsupportedOperationException.class, () -> before.clear());
                assertThrows(UnsupportedOperationException.class, () -> after.clear());
                return permitted.get();
            });
            long id = binding.readCommands().bindingId();
            assertEquals(INVALID, binding.execute(new Apply(id, 1, 0,
                    proposal(new ColorListEntry(B, null), new ColorListEntry(" TNT ", null)))).result());
            assertEquals(INVALID, binding.execute(new Apply(id, 2, 0,
                    proposal(new ColorListEntry(A, new Color(0x80123456, false))))).result());
            var next = proposal(new ColorListEntry(A, null), new ColorListEntry(B, new Color(0xFF123456, true)));
            assertEquals(BEGUN, binding.execute(new Begin(id, 3, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 4, 3, next)).result());
            permitted.set(false);
            assertEquals(READ_ONLY, binding.execute(new Commit(id, 5, 3)).result());
            assertEquals(0L, model.revision());
            assertEquals(Set.of(A), model.get());
            permitted.set(true);
            assertEquals(BEGUN, binding.execute(new Begin(id, 6, 0)).result());
            assertEquals(PREVIEWED, binding.execute(new Preview(id, 7, 6, next)).result());
            assertEquals(INVALID, binding.execute(new Preview(id, 8, 6, new Text("bad"))).result());
            assertEquals(NO_PREVIEW, binding.execute(new Commit(id, 9, 6)).result());
            assertEquals(0L, model.revision());
        }
    }
}
