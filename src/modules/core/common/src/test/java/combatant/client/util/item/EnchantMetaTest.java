/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class EnchantMetaTest {
    @Test
    void preservesSingleWordCaseAndEmptyLabels() {
        assertEquals("", EnchantMeta.abbreviate(null));
        assertEquals("", EnchantMeta.abbreviate(" \t---!"));
        assertEquals("sha", EnchantMeta.abbreviate("--sharpness!!"));
        assertEquals("Защ", EnchantMeta.abbreviate("Защита"));
    }

    @Test
    void prefersLongWordsEvenAfterThreeShortInitials() {
        assertEquals("BA", EnchantMeta.abbreviate("Bane of Arthropods"));
        assertEquals("ЗС", EnchantMeta.abbreviate("Защита от снарядов"));
        assertEquals("ABC", EnchantMeta.abbreviate("a b c d"));
        assertEquals("XYZ", EnchantMeta.abbreviate("a b c Xavier Yellow Zebra Other"));
    }

    @Test
    void keepsSupplementaryLettersAndAllUnicodeNumberCategories() {
        assertEquals("𐐨𐐩𐐪", EnchantMeta.abbreviate("𐐨𐐩𐐪𐐫"));
        assertEquals("𐐀A", EnchantMeta.abbreviate("𐐨𐐩𐐪 Alpha"));
        assertEquals("Ⅳ²3", EnchantMeta.abbreviate("Ⅳ²34"));
        assertEquals("Ⅳ²3", EnchantMeta.abbreviate("ⅳ ² 3"));
        assertEquals("AL", EnchantMeta.abbreviate("Alpha\u0301 Light"));
    }
}
