/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ScriptedInventoryHudPanelCacheTest {
    @Test
    void shouldRefreshCopyDetectsOnlyActualSlotChanges() {
        Object itemA = new Object();
        Object itemB = new Object();
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                false, itemA, itemA, 16, 16, 0, 0, 0, 0, 42, 42));
        assertFalse(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemA, 16, 16, 0, 0, 0, 0, 42, 42));
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemB, 16, 16, 0, 0, 0, 0, 42, 42));
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemA, 16, 15, 0, 0, 0, 0, 42, 42));
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemA, 16, 16, 0, 1, 100, 100, 42, 42));
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemA, 16, 16, 0, 0, 100, 200, 42, 42));
        assertTrue(ScriptedInventoryHudPanel.shouldRefreshCopy(
                true, itemA, itemA, 16, 16, 0, 0, 0, 0, 42, 99));
    }

    @Test
    void patchCacheReusesStableCountAndColorStrings() {
        var cache = new ScriptedInventoryHudPanel.PatchCache();
        String c1 = cache.itemCountText(27L);
        assertSame(c1, cache.itemCountText(27L));
        assertEquals("27", c1);
        assertNotSame(c1, cache.itemCountText(28L));

        String icon = cache.iconColorHex(0xFF112233);
        assertSame(icon, cache.iconColorHex(0xFF112233));
        assertEquals("#FF112233", icon);
        assertNotSame(icon, cache.iconColorHex(0xFF445566));

        String start = cache.gradientStartHex(0xFF102030);
        assertSame(start, cache.gradientStartHex(0xFF102030));
        String end = cache.gradientEndHex(0xFF405060);
        assertSame(end, cache.gradientEndHex(0xFF405060));
    }
}
