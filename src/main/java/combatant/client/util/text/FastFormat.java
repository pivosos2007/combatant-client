/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import java.util.Locale;

/**
 * Locale-independent formatting of integer fields and fixed decimal quantities.
 *
 * <p>Nonnegative two-digit fields use a shared string cache. Decimal methods
 * use the fast integer path when the scaled magnitude is safely separated
 * from a rounding boundary. Large magnitudes and ambiguous rounding cases
 * use the root-locale formatter; negative zero and the sign of a negative
 * value rounded to zero are retained.
 */
public enum FastFormat {
    ;

    private static final String[] TWO_DIGITS = new String[100];
    // Keep the scaled magnitude well below the long limit and the loss of integer precision.
    private static final double MAX_FAST_SCALED = 1.0E15;

    static {
        for (int i = 0; i < TWO_DIGITS.length; i++) {
            TWO_DIGITS[i] = i < 10 ? "0" + i : Integer.toString(i);
        }
    }

    /**
     * Formats a nonnegative single-digit field with a leading zero.
     *
     * @param value integer field, including negative values
     * @return cached text for 0 through 99, otherwise the signed decimal representation
     */
    public static String pad2(long value) {
        if (value >= 0L && value < 100L) {
            return TWO_DIGITS[(int) value];
        }
        return Long.toString(value);
    }

    /**
     * Joins two independently formatted fields without normalizing their ranges.
     *
     * @param first leading field
     * @param second trailing field
     * @return colon-separated fields formatted by {@link #pad2(long)}
     */
    public static String clock(long first, long second) {
        return pad2(first) + ":" + pad2(second);
    }

    /**
     * Joins three independently formatted fields without carrying between them.
     *
     * @param first leading field
     * @param second middle field
     * @param third trailing field
     * @return colon-separated fields formatted by {@link #pad2(long)}
     */
    public static String clock(long first, long second, long third) {
        return pad2(first) + ":" + pad2(second) + ":" + pad2(third);
    }

    /**
     * Formats a minute and second pair without converting or normalizing either field.
     *
     * @param minutes leading field in minutes
     * @param seconds trailing field in seconds
     * @return unpadded minutes followed by a colon and seconds formatted by {@link #pad2(long)}
     */
    public static String minutesSeconds(long minutes, long seconds) {
        return minutes + ":" + pad2(seconds);
    }

    /**
     * Formats a quantity with one decimal place using the fixed-decimal path.
     *
     * @param value quantity to format
     * @return decimal text or {@link Double#toString(double)} for nonfinite values
     */
    public static String oneDecimal(double value) {
        return fixed(value, 1);
    }

    /**
     * Formats a quantity with two decimal places using the fixed-decimal path.
     *
     * @param value quantity to format
     * @return decimal text or {@link Double#toString(double)} for nonfinite values
     */
    public static String twoDecimals(double value) {
        return fixed(value, 2);
    }

    /**
     * Formats a quantity rounded to zero fractional digits, without saturating
     * finite values outside the range of a {@code long}.
     *
     * @param value quantity to format
     * @return integer text, retaining the sign of negative zero; nonfinite values
     *         use {@link Double#toString(double)}
     */
    public static String noDecimals(double value) {
        return fixed(value, 0);
    }

    /**
     * Formats zero, one or two fractional digits with half-up decimal rounding.
     * The fast path is limited to scaled magnitudes below {@link #MAX_FAST_SCALED}
     * and values separated from the half-integer boundary by more than two ULPs.
     * The fallback handles decimal conversion near ties and large magnitudes.
     *
     * @param value quantity to format
     * @param decimals supported fractional digit count (0, 1 or 2)
     * @return formatted text, or the standard double text for nonfinite values
     */
    private static String fixed(double value, int decimals) {
        if (!Double.isFinite(value)) return Double.toString(value);
        long scale = decimals == 0 ? 1L : decimals == 1 ? 10L : 100L;
        double magnitude = Math.abs(value) * scale;
        if (magnitude >= MAX_FAST_SCALED) return formatFallback(value, decimals);
        // Binary scaling and shortest-decimal conversion can disagree near a half-integer.
        double half = Math.floor(magnitude) + 0.5;
        if (Math.abs(magnitude - half) <= 2.0 * Math.ulp(magnitude)) {
            return formatFallback(value, decimals);
        }
        long scaled = Math.round(magnitude);
        boolean negative = Double.doubleToRawLongBits(value) < 0L;
        if (decimals == 0) return negative ? "-" + scaled : Long.toString(scaled);
        long whole = scaled / scale;
        long fraction = scaled % scale;
        StringBuilder out = new StringBuilder(12);
        if (negative) out.append('-');
        out.append(whole).append('.');
        if (decimals == 2 && fraction < 10L) out.append('0');
        out.append(fraction);
        return out.toString();
    }

    /**
     * Delegates boundary and large-magnitude cases to the decimal formatter.
     *
     * @param value finite quantity to format
     * @param decimals supported fractional digit count
     * @return root-locale fixed-decimal text
     */
    private static String formatFallback(double value, int decimals) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value);
    }
}
