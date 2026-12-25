/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class KeyBindValueTest {

    @Test
    void storesTypedCanonicalChordAndSerializesOnlyAtBoundary() {
        KeyBindValue value = new KeyBindValue("probe_bind", "a+left_ctrl+a");
        assertEquals(InputKeyCatalog.parseChord("LEFT_CTRL+A"), value.get());
        assertEquals("LEFT_CTRL+A", value.serialized());
        assertEquals("LEFT_CTRL+A", value.toJson());

        MutationResult applied = value.set(InputKeyCatalog.parseChord("B+LEFT_SHIFT"));
        assertTrue(applied.isApplied());
        assertEquals(InputKeyCatalog.parseChord("LEFT_SHIFT+B"), value.get());
        assertEquals("LEFT_SHIFT+B", value.toJson());
        assertFalse(value.isNone());

        LoadResult loaded = value.fromJson("NONE");
        assertEquals(LoadResult.Status.APPLIED, loaded.status());
        assertTrue(value.isNone());
        assertEquals(InputChord.EMPTY, value.get());
        assertEquals("NONE", value.toJson());
    }

    @Test
    void invalidDefaultsAreUnboundAndInvalidWritesOrLoadsLeaveStateIntact() {
        KeyBindValue invalidDefault = new KeyBindValue("invalid_default_bind", "not-a-key");
        assertTrue(invalidDefault.isNone());
        assertEquals("NONE", invalidDefault.toJson());

        KeyBindValue value = new KeyBindValue("bound_bind", "A");
        assertEquals(MutationResult.Outcome.INVALID, value.set(null).outcome());
        assertEquals("A", value.serialized());

        LoadResult invalid = value.fromJson("not-a-key");
        assertEquals(LoadResult.Status.INVALID, invalid.status());
        assertEquals("A", value.serialized());
        assertEquals(LoadResult.Status.IGNORED, value.fromJson(42).status());
        assertEquals("A", value.serialized());
    }
}
