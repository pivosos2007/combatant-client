/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.math.BigInteger;

/** Shared data-key encoding for eager and indexed collections, matching the V8 value transport. */
public final class UiCollectionKeys {
    public static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    public static final int MAX_BIGINT_BITS = 4096;

    private UiCollectionKeys() { }

    public static String encoded(Object value) { return prefixed("", value); }

    public static String prefixed(String prefix, String value) {
        requireNonblank(value, "Collection string key");
        return prefix + "s:" + value;
    }

    public static String prefixed(String prefix, long value) {
        return prefix + (value >= -MAX_SAFE_INTEGER && value <= MAX_SAFE_INTEGER ? "n:" : "b:") + value;
    }

    public static String prefixed(String prefix, double value) {
        if (!Double.isFinite(value) || value != Math.rint(value)
                || value < -MAX_SAFE_INTEGER || value > MAX_SAFE_INTEGER) {
            throw new IllegalArgumentException("Collection number key must be a safe integer");
        }
        return prefixed(prefix, (long) value); // Includes canonicalizing -0 to 0.
    }

    public static String prefixed(String prefix, BigInteger value) {
        if (value == null || value.bitLength() > MAX_BIGINT_BITS) throw new IllegalArgumentException("Invalid collection BigInt key");
        return prefix + "b:" + value;
    }

    public static String prefixed(String prefix, Object value) {
        if (value instanceof String text) return prefixed(prefix, text);
        if (value instanceof BigInteger integer) return prefixed(prefix, integer);
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return prefixed(prefix, ((Number) value).longValue());
        }
        if (value instanceof Float || value instanceof Double) return prefixed(prefix, ((Number) value).doubleValue());
        throw new IllegalArgumentException("Collection key must be a string, safe Number or transported BigInt");
    }

    public static String virtualPrefix(String collectionId) {
        requireNonblank(collectionId, "Virtual collection ID");
        return "@collection:virtual:" + collectionId.length() + ':' + collectionId + ':';
    }

    public static void requireNonblank(String value, String label) {
        if (value != null) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                // ECMAScript String.trim whitespace (not Java String.isBlank).
                if (!(c >= 0x0009 && c <= 0x000D || c == 0x0020 || c == 0x00A0 || c == 0x1680
                        || c >= 0x2000 && c <= 0x200A || c == 0x2028 || c == 0x2029
                        || c == 0x202F || c == 0x205F || c == 0x3000 || c == 0xFEFF)) return;
            }
        }
        throw new IllegalArgumentException(label + " must be nonblank");
    }
}
