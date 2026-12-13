/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;
import java.util.HexFormat;

public interface ColorValue {
    /** Straight ARGB bits, including the static fallback in rainbow mode. */
    record Semantic(int argb, boolean rainbow) {
        private static final HexFormat HEX = HexFormat.of().withUpperCase();

        /** Decodes a normalized model literal, or null if its shape is invalid. No animated sample is taken. */
        public static Semantic parse(String literal, boolean alpha) {
            if (literal == null || literal.length() > 13) return null;
            boolean rainbow = literal.regionMatches(true, 0, "RNB", 0, 3);
            boolean rgba = !rainbow && literal.regionMatches(true, 0, "RGBA", 0, 4);
            if (rainbow && literal.length() == 3) return new Semantic(-1, true);
            if (rgba && !alpha) return null;
            int start = rainbow ? 3 : rgba ? 4 : 0;
            if (literal.length() <= start || literal.charAt(start) != '#') return null;
            int length = literal.length() - start - 1;
            if (length != 6 && (length != 8 || !alpha)) return null;
            try {
                int bits = HexFormat.fromHexDigits(literal, start + 1, literal.length());
                int argb = length == 6 ? 0xFF000000 | bits : rgba ? (bits >>> 8) | (bits << 24) : bits;
                return new Semantic(argb, rainbow);
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }

        /** Returns null for a non-opaque proposal targeting an RGB model. */
        public String literal(boolean alpha) {
            if (!alpha && (argb >>> 24) != 255) return null;
            String hex = HEX.toHexDigits(argb);
            return (rainbow ? "RNB#" : "#") + (alpha ? hex : hex.substring(2));
        }
    }

    /** Exact model types whose mutations and loads publish ConfigValue revisions. */
    static boolean supportsAtomicEdits(ConfigValue<?> model) {
        return model != null && (model.getClass() == RGBColorValue.class || model.getClass() == RGBAColorValue.class);
    }

    String get();

    MutationResult set(String value);

    int getArgb();

    boolean supportsAlpha();

    boolean isRainbow();

    String toRainbowValue();

    String rainbowFallbackHex();
}
