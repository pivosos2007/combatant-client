/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class UiColorParseCacheTest {
    private static final String[] PARITY_CASES = {
            null, "", " ", "\t\n", "\u2003", "\u00a0",
            "#", "##", "#fff", "12345", "1234567", "123456789", "1234567890",
            "000000", "ffffff", "FFFFFF", "#ff0000", " #00ff00 ", "\t#123abc\n",
            "ff8000", "#FF8000", "00000000", "ffffffff", "FFFFFFFF", "#80ff0000", "#ffffffff",
            " # 123456", "#12345g", "gggggg", "0x1234", "xyzxyz", "#1234567", "123456z8",
            "#ff00 0", "ff 000", "+fffff", "-000000", "+1234567", "-1234567", "#+12345",
            "\uff11\uff12\uff13\uff14\uff15\uff16",
            "\uff18\uff10\uff46\uff46\uff10\uff10\uff10\uff10",
            "\u0661\u0662\u0663\u0664\u0665\u0666",
            "\u0668\u0660\u066f\u066f\u0660\u0660\u0660\u0660"
    };
    private static final int[] FALLBACKS = {0, -1, 0x12345678, 0x7FFFFFFF, 0x80000000};

    @Test
    void standardFormatsMatchLegacyParser() {
        Object[][] cases = {
                {"ff0000", 0xFFFF0000},
                {"FF8000", 0xFFFF8000},
                {"#00ff00", 0xFF00FF00},
                {"  #123abc  ", 0xFF123ABC},
                {"000000", 0xFF000000},
                {"80ff0000", 0x80FF0000},
                {"#7f123456", 0x7F123456},
                {"00000000", 0x00000000},
                {"ffffffff", 0xFFFFFFFF},
                {null, 0xCAFEBABE},
                {"   ", 0xCAFEBABE},
                {"#xyzxyz", 0xCAFEBABE}
        };
        for (Object[] entry : cases) {
            String value = (String) entry[0];
            int expected = (Integer) entry[1];
            assertEquals(expected, UiColor.parse(value, 0xCAFEBABE), String.valueOf(value));
            assertEquals(legacyParse(value, 0xCAFEBABE), UiColor.parse(value, 0xCAFEBABE), String.valueOf(value));
        }
    }

    @Test
    void everySampleMatchesLegacyParserAcrossFallbacks() {
        for (String value : PARITY_CASES) {
            for (int fallback : FALLBACKS) {
                assertEquals(legacyParse(value, fallback), UiColor.parse(value, fallback),
                        "value=" + printable(value) + " fallback=" + Integer.toHexString(fallback));
            }
        }
    }

    @Test
    void randomizedInputsMatchLegacyParser() {
        String alphabet = "0123456789abcdefABCDEF#+- xgG\t\n\u2003\uff11\uff12";
        Random random = new Random(0x5EEDC0DEL);
        for (int sample = 0; sample < 4000; sample++) {
            int length = random.nextInt(11);
            StringBuilder builder = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                builder.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String value = builder.toString();
            int fallback = sample % 2 == 0 ? 0xCAFEBABE : 0x11223344;
            assertEquals(legacyParse(value, fallback), UiColor.parse(value, fallback),
                    "value=" + printable(value));
        }
    }

    @Test
    void malformedInputsAreNeverCached() {
        String malformed = "#not-hex";
        assertEquals(11, UiColor.parse(malformed, 11));
        assertEquals(22, UiColor.parse(malformed, 22));
        assertEquals(0xCAFEBABE, UiColor.parse("      ", 0xCAFEBABE));
        assertEquals(0xDEADBEEF, UiColor.parse("      ", 0xDEADBEEF));
    }

    @Test
    void validInputsStayCorrectAcrossCacheCollisions() {
        int patterns = 1500; // More entries than the 512-slot direct-mapped cache guarantees evictions.
        String[] inputs = new String[patterns];
        for (int i = 0; i < patterns; i++) {
            inputs[i] = String.format("#%06x", i);
        }
        for (int i = 0; i < patterns; i++) {
            int expected = 0xFF000000 | i;
            assertEquals(expected, UiColor.parse(inputs[i], 0xCAFEBABE), inputs[i]);
        }
        for (int i = patterns - 1; i >= 0; i--) {
            int expected = 0xFF000000 | i;
            assertEquals(expected, UiColor.parse(new String(inputs[i]), 0xCAFEBABE), inputs[i]);
        }
        assertEquals(0x80112233, UiColor.parse(new String("#80112233"), 0));
        assertEquals(0x80112233, UiColor.parse("#80112233", 0xFFFFFFFF));
    }

    private static String printable(String value) {
        if (value == null) return "<null>";
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 0x20 && c < 0x7F) builder.append(c);
            else builder.append(String.format("\\u%04x", (int) c));
        }
        return builder.toString();
    }

    /** Verbatim copy of the parser before the allocation-free/cached implementation. */
    private static int legacyParse(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        String text = value.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        try {
            if (text.length() == 6) {
                return 0xFF000000 | Integer.parseUnsignedInt(text, 16);
            }
            if (text.length() == 8) {
                return (int) Long.parseLong(text, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }
}
