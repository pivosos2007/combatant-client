/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

public enum UiColor {
    ;
    private static final int HEX_CACHE_MASK = 4095;
    private static final long HEX_MISS = Long.MIN_VALUE;
    private static final HexEntry[] HEX_CACHE = new HexEntry[HEX_CACHE_MASK + 1];
    private record HexEntry(String key, int argb) { }

    private static long cachedHex(String value, int hash) {
        HexEntry entry = HEX_CACHE[(hash ^ (hash >>> 16)) & HEX_CACHE_MASK];
        if (entry != null && (entry.key == value || entry.key.equals(value))) {
            return entry.argb & 0xFFFFFFFFL;
        }
        return HEX_MISS;
    }

    private static void cacheHex(String value, int hash, int argb) {
        HEX_CACHE[(hash ^ (hash >>> 16)) & HEX_CACHE_MASK] = new HexEntry(value, argb);
    }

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
        if (value == null || value.isBlank()) return fallback;
        int length = value.length();
        if (length == 9 && value.charAt(0) == '#') {
            int hash = value.hashCode();
            long cached = cachedHex(value, hash);
            if (cached != HEX_MISS) return (int) cached;
            long parsed = hex(value, 1, 9);
            if (parsed < 0) return fallback;
            int argb = (int) parsed;
            cacheHex(value, hash, argb);
            return argb;
        }
        if (length == 7 && value.charAt(0) == '#') {
            int hash = value.hashCode();
            long cached = cachedHex(value, hash);
            if (cached != HEX_MISS) return (int) cached;
            long parsed = hex(value, 1, 7);
            if (parsed < 0) return fallback;
            int argb = (int) (0xFF000000L | parsed);
            cacheHex(value, hash, argb);
            return argb;
        }
        String text = value.trim();
        if (text.startsWith("#")) {
            text = text.substring(1);
        }
        long parsed = hex(text, 0, text.length());
        if (parsed < 0) return fallback;
        if (text.length() == 6) return 0xFF000000 | (int) parsed;
        if (text.length() == 8) return (int) parsed;
        return fallback;
    }

    private static long hex(String text, int start, int end) {
        if (end - start != 6 && end - start != 8) return -1L;
        long result = 0L;
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            int digit;
            if (c >= '0' && c <= '9') digit = c - '0';
            else if (c >= 'a' && c <= 'f') digit = c - 'a' + 10;
            else if (c >= 'A' && c <= 'F') digit = c - 'A' + 10;
            else return -1L;
            result = (result << 4) | digit;
        }
        return result;
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
