/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

public enum UiColor {
    ;

    private static final int PARSE_CACHE_SLOTS = 512;
    private static final ParsedColor[] PARSE_CACHE = new ParsedColor[PARSE_CACHE_SLOTS];

    public static int withAlpha(int argb, float alpha) {
        int a = Math.round(clamp01(alpha) * 255.0f);
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    public static int multiplyAlpha(int argb, float alpha) {
        int base = (argb >>> 24) & 0xFF;
        int a = Math.round(base * clamp01(alpha));
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    public static int parse(String value, int fallback) {
        if (value == null || value.isEmpty()) return fallback;
        int hash = value.hashCode();
        int slot = (hash ^ (hash >>> 16) ^ value.length()) & (PARSE_CACHE_SLOTS - 1);
        ParsedColor cached = PARSE_CACHE[slot];
        if (cached != null && (cached.source == value || cached.source.equals(value))) return cached.argb;
        if (value.isBlank()) return fallback;
        long parsed = parseHex(value);
        if (parsed < 0L) return fallback;
        int argb = (int) parsed;
        PARSE_CACHE[slot] = new ParsedColor(value, argb);
        return argb;
    }

    /**
     * Mirrors the historical trim + optional '#' + Integer.parseUnsignedInt/Long.parseLong parser
     * without substring allocations. Returns an unsigned 32-bit ARGB value in a long, or -1 on failure.
     */
    private static long parseHex(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) <= ' ') start++;
        while (end > start && value.charAt(end - 1) <= ' ') end--;
        if (start >= end) return -1L;
        if (value.charAt(start) == '#') start++;
        int length = end - start;
        if (length == 6) return parseRgb(value, start, end);
        if (length == 8) return parseArgb(value, start, end);
        return -1L;
    }

    /** Six-digit path: 0xFF000000 | Integer.parseUnsignedInt(text, 16). */
    private static long parseRgb(String value, int start, int end) {
        int index = start;
        char first = value.charAt(index);
        if (first == '-') return -1L; // parseUnsignedInt rejects a leading minus sign.
        if (first == '+') {
            index++;
            if (index == end) return -1L;
        }
        long parsed = 0L;
        for (; index < end; index++) {
            int digit = Character.digit(value.charAt(index), 16);
            if (digit < 0) return -1L;
            parsed = (parsed << 4) | digit;
        }
        return 0xFF000000L | parsed;
    }

    /** Eight-digit path: (int) Long.parseLong(text, 16), including an optional leading sign. */
    private static long parseArgb(String value, int start, int end) {
        int index = start;
        boolean negative = false;
        char first = value.charAt(index);
        if (first < '0') {
            if (first == '-') negative = true;
            else if (first != '+') return -1L;
            index++;
            if (index == end) return -1L;
        }
        long parsed = 0L;
        for (; index < end; index++) {
            int digit = Character.digit(value.charAt(index), 16);
            if (digit < 0) return -1L;
            parsed = (parsed << 4) | digit;
        }
        if (negative) parsed = -parsed;
        return parsed & 0xFFFFFFFFL;
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private record ParsedColor(String source, int argb) {
    }
}
