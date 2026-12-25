/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TotemSlotPickerTest {
    private static boolean[] slots(int... idx) {
        boolean[] out = new boolean[36];
        for (int i : idx) out[i] = true;
        return out;
    }

    @Test
    void noTotemReturnsMinusOne() {
        assertEquals(-1, TotemSlotPicker.pick(slots(), slots(), true, false, -1));
    }

    @Test
    void mainInventoryFirstUnlessHotbarPreferred() {
        boolean[] totem = slots(2, 20);
        assertEquals(20, TotemSlotPicker.pick(totem, slots(), false, false, -1));
        assertEquals(2, TotemSlotPicker.pick(totem, slots(), false, true, -1));
    }

    @Test
    void hotbarIsUsedWhenMainInventoryHasNone() {
        assertEquals(4, TotemSlotPicker.pick(slots(4), slots(), false, false, -1));
    }

    @Test
    void enchantedOnlyAsLastResortWhenSaving() {
        assertEquals(30, TotemSlotPicker.pick(slots(10, 30), slots(10), true, false, -1));
        assertEquals(10, TotemSlotPicker.pick(slots(10), slots(10), true, false, -1));
        assertEquals(10, TotemSlotPicker.pick(slots(10, 30), slots(10), false, false, -1));
    }

    @Test
    void excludedSlotIsSkipped() {
        assertEquals(-1, TotemSlotPicker.pick(slots(8), slots(), false, false, 8));
        assertEquals(12, TotemSlotPicker.pick(slots(8, 12), slots(), false, true, 8));
    }

    @Test
    void plainTotemWinsOverEarlierEnchantedOneInSameScanOrder() {
        boolean[] enchanted = new boolean[36];
        enchanted[1] = true;
        assertEquals(20, TotemSlotPicker.pick(slots(1, 20), enchanted, true, true, -1));
    }

    @Test
    void excludedPlainTotemLeavesEnchantedFallback() {
        boolean[] enchanted = new boolean[36];
        enchanted[5] = true;
        assertEquals(5, TotemSlotPicker.pick(slots(5, 20), enchanted, true, true, 20));
        assertEquals(-1, TotemSlotPicker.pick(slots(20), slots(), true, true, 20));
    }

    @Test
    void shortArraysIgnoreOutOfRangeSlotsInsteadOfFailing() {
        assertEquals(1, TotemSlotPicker.pick(new boolean[]{false, true}, new boolean[]{false, false},
                true, false, -1));
        assertEquals(-1, TotemSlotPicker.pick(new boolean[]{false}, new boolean[]{false},
                true, false, -1));
    }
}
