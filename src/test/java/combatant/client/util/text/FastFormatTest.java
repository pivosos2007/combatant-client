/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Regression coverage for fixed-decimal rounding and field formatting. */
class FastFormatTest {
    @Test
    void preservesSignWhenRoundedToZero() {
        assertEquals("-0", FastFormat.noDecimals(-0.0));
        assertEquals("-0.0", FastFormat.oneDecimal(-0.01));
        assertEquals("-0.00", FastFormat.twoDecimals(-0.001));
        assertEquals("0.00", FastFormat.twoDecimals(0.0));
    }

    @Test
    void handlesDecimalTiesAndAdjacentValues() {
        assertEquals("1.01", FastFormat.twoDecimals(1.005));
        assertEquals("-1.01", FastFormat.twoDecimals(-1.005));
        for (double tie : new double[]{0.005, 0.05, 0.5, 1.005, 2.675, 9.995, 99.95, 999.5}) {
            for (double value : new double[]{Math.nextDown(tie), tie, Math.nextUp(tie)}) {
                assertMatchesFormatter(value);
                assertMatchesFormatter(-value);
            }
        }
    }

    @Test
    void handlesLargeAndNonfiniteValues() {
        for (double value : new double[]{1e13, 1e14, 1e15, 1e19, -1e20,
                Double.MAX_VALUE, -Double.MAX_VALUE, Double.MIN_VALUE, -Double.MIN_VALUE,
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertMatchesFormatter(value);
        }
    }

    @Test
    void matchesRootLocaleFormatterForRepresentativeValues() {
        Random random = new Random(0xCBF012L);
        for (int i = 0; i < 2048; i++) {
            assertMatchesFormatter((random.nextDouble() - 0.5) * 2e6);
            assertMatchesFormatter(Double.longBitsToDouble(random.nextLong()));
        }
    }

    @Test
    void keepsIndependentIntegerFields() {
        assertEquals("07", FastFormat.pad2(7));
        assertEquals("-1", FastFormat.pad2(-1));
        assertEquals("100", FastFormat.pad2(100));
        assertEquals("01:75", FastFormat.clock(1, 75));
        assertEquals("01:02:03", FastFormat.clock(1, 2, 3));
        assertEquals("1:05", FastFormat.minutesSeconds(1, 5));
    }

    private static void assertMatchesFormatter(double value) {
        assertEquals(String.format(Locale.ROOT, "%.0f", value), FastFormat.noDecimals(value));
        assertEquals(String.format(Locale.ROOT, "%.1f", value), FastFormat.oneDecimal(value));
        assertEquals(String.format(Locale.ROOT, "%.2f", value), FastFormat.twoDecimals(value));
    }
}
