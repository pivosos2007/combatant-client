/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;

final class LegacyTextUtilTest {
    @Test
    void markerFreeTextReusesInputWithoutCopying() {
        String plain = new String(new char[]{'a', 'b', 'c'});
        assertSame(plain, LegacyTextUtil.stripLegacy(plain));
        assertSame(plain, LegacyTextUtil.ampersandToSection(plain));
        assertEquals("", LegacyTextUtil.stripLegacy(null));
        assertNull(LegacyTextUtil.ampersandToSection(null));
    }

    @Test
    void rgbNormalizationPreservesPrefixSuffixAndDigitCase() {
        String expected = "prefix §x§a§B§1§2§c§D suffix";
        assertEquals(expected, LegacyTextUtil.ampersandToSection("prefix &#aB12cD suffix"));
        assertEquals(expected, LegacyTextUtil.ampersandToSection("prefix &X&a&B&1&2&c&D suffix"));
        assertEquals("prefix  suffix", LegacyTextUtil.stripLegacy(expected));
        assertEquals("prefix  suffix", LegacyTextUtil.stripLegacy("prefix &#aB12cD suffix"));
    }

    @Test
    void malformedAndLiteralMarkersRetainExistingFallback() {
        assertEquals("a&#12z456b", LegacyTextUtil.ampersandToSection("a&#12z456b"));
        assertEquals("a§x§1§2§Zb", LegacyTextUtil.ampersandToSection("a&x&1&2&Zb"));
        assertEquals("a&?b§", LegacyTextUtil.stripLegacy("a&?b§"));
        assertEquals("ab", LegacyTextUtil.stripLegacy("a&qb"));
    }

    @Test
    void parsesLegacyCodeSplitAcrossComponentSiblings() {
        Component split = Component.literal("&").append(Component.literal("3Player"));
        assertEquals("Player", LegacyTextUtil.convertLegacyCodesRobust(split).getString());
    }

    @Test
    void keepsNativeStyledComponentsWhenNoRawLegacyMarkerLeaks() {
        Component styled = Component.literal("Player").withColor(0x55FFFF);
        Component converted = LegacyTextUtil.convertLegacyCodesRobust(styled);
        assertEquals("Player", converted.getString());
        assertEquals(styled, converted);
    }
}
