/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.math.BigInteger;

/**
 * Type-tagged data identity for eager and indexed collections, matching the V8 value transport.
 * Strings, safe integral Numbers and BigInts have separate domains ({@code s:}, {@code n:},
 * {@code b:}); a Java long outside the safe Number range uses the BigInt domain. Encoding
 * preserves the original string and decimal integer value. It does not allocate or retain a
 * component identity, enforce uniqueness within a collection, or escape an arbitrary prefix.
 */
public final class UiCollectionKeys {
    public static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    public static final int MAX_BIGINT_BITS = 4096;

    private UiCollectionKeys() { }

    /**
     * Encodes an unprefixed data key using the accepted Java transport types.
     * @param value nonblank String, integral primitive wrapper, safe integral floating value or BigInteger
     * @return type-tagged key
     * @throws IllegalArgumentException for an unsupported or invalid value
     */
    public static String encoded(Object value) { return prefixed("", value); }

    /** Encodes a nonblank string without trimming or converting numeric-looking text. */
    public static String prefixed(String prefix, String value) {
        requireNonblank(value, "Collection string key");
        return prefix + "s:" + value;
    }

    /** Encodes all signed long values exactly, selecting the safe Number or BigInt tag by range. */
    public static String prefixed(String prefix, long value) {
        return prefix + (value >= -MAX_SAFE_INTEGER && value <= MAX_SAFE_INTEGER ? "n:" : "b:") + value;
    }

    /**
     * Encodes an integral safe Number; negative zero and positive zero have the same key.
     * @throws IllegalArgumentException for fractional, non-finite or out-of-safe-range values
     */
    public static String prefixed(String prefix, double value) {
        if (!Double.isFinite(value) || value != Math.rint(value)
                || value < -MAX_SAFE_INTEGER || value > MAX_SAFE_INTEGER) {
            throw new IllegalArgumentException("Collection number key must be a safe integer");
        }
        return prefixed(prefix, (long) value); // Includes canonicalizing -0 to 0.
    }

    /**
     * Preserves the BigInt tag even for values representable as a safe Number.
     * @throws IllegalArgumentException for null or a value exceeding the BigInteger bit-length bound
     */
    public static String prefixed(String prefix, BigInteger value) {
        if (value == null || value.bitLength() > MAX_BIGINT_BITS) throw new IllegalArgumentException("Invalid collection BigInt key");
        return prefix + "b:" + value;
    }

    /** Dispatches only the explicitly supported value types; arbitrary Number subclasses are rejected. */
    public static String prefixed(String prefix, Object value) {
        if (value instanceof String text) return prefixed(prefix, text);
        if (value instanceof BigInteger integer) return prefixed(prefix, integer);
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return prefixed(prefix, ((Number) value).longValue());
        }
        if (value instanceof Float || value instanceof Double) return prefixed(prefix, ((Number) value).doubleValue());
        throw new IllegalArgumentException("Collection key must be a string, safe Number or transported BigInt");
    }

    /**
     * Builds a collection namespace using the ID's UTF-16 code-unit count and original text.
     * The length delimiter prevents embedded colons in the ID from changing the key boundary.
     * @throws IllegalArgumentException for a null or blank collection ID
     */
    public static String virtualPrefix(String collectionId) {
        requireNonblank(collectionId, "Virtual collection ID");
        return "@collection:virtual:" + collectionId.length() + ':' + collectionId + ':';
    }

    /**
     * Validates against ECMAScript trim whitespace rather than Java's isBlank rules.
     * Does not trim or otherwise rewrite a valid key.
     * @throws IllegalArgumentException if the value is null, empty or entirely trim whitespace
     */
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
