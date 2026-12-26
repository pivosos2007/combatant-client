/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.Optional;

/**
 * Compatibility parser for legacy server text markup. Ampersand markers are
 * interpreted heuristically, including unsupported plugin letter codes; this
 * is not a lossless parser for arbitrary literal text.
 */
public enum LegacyTextUtil {
    ;

    /**
     * Removes recognized legacy markers after ampersand normalization, including
     * RGB sequences and unsupported letter codes. Null input yields an empty
     * string; unrecognized punctuation markers and trailing signs remain literal.
     *
     * @param s raw server text, possibly null
     * @return text without recognized formatting sequences
     */
    public static String stripLegacy(String s) {
        if (s == null || s.isEmpty()) return "";
        return stripSectionCodes(ampersandToSection(s));
    }

    /** Removes section-sign markers without interpreting ampersands again. */
    private static String stripSectionCodes(String s) {
        if (s == null || s.isEmpty()) return "";
        int first = s.indexOf('§');
        if (first < 0) return s;
        StringBuilder out = new StringBuilder(s.length()).append(s, 0, first);
        for (int i = first; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '§' && i + 1 < s.length()) {
                char code = s.charAt(i + 1);
                if ((code == 'x' || code == 'X') && i + 13 < s.length()) {
                    boolean ok = true;
                    for (int j = i + 2, k = 0; k < 6; k++, j += 2) {
                        if (j + 1 >= s.length() || s.charAt(j) != '§' || !isHex(s.charAt(j + 1))) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        i += 13;
                        continue;
                    }
                }
                if (isLegacyCode(code) || Character.toLowerCase(code) == 'g' || code == '/' || isPotentialLegacyCode(code)) {
                    i++;
                    continue;
                }
            }
            out.append(ch);
        }
        return out.toString();
    }

    /**
     * Interprets legacy formatting independently within each visited text segment,
     * using its effective style as the reset baseline. Native styles are retained
     * as the basis for converted literals, but component structure is flattened
     * when conversion occurs. Formatting does not carry across segment boundaries.
     *
     * @param in source component, possibly null
     * @return the original component if no conversion is detected, a rebuilt
     *         component otherwise, or an empty component for null
     */
    public static Component convertLegacyCodes(Component in) {
        if (in == null) return Component.empty();

        final MutableComponent out = Component.empty();
        final boolean[] changed = {false};

        in.visitWithoutResult((style, string) -> {
            if (string == null || string.isEmpty()) return Optional.empty();

            // Convert legacy formatting within each segment without losing hover or click styles.
            String s = string;
            if (s.indexOf('&') >= 0) {
                String conv = ampersandToSection(s);
                if (!conv.equals(s)) {
                    s = conv;
                    changed[0] = true;
                }
            }

            if (s.indexOf('§') < 0) {
                out.append(Component.literal(s).setStyle(style == null ? Style.EMPTY : style));
                return Optional.empty();
            }

            changed[0] = true;
            out.append(parseLegacySegment(s, style == null ? Style.EMPTY : style));
            return Optional.empty();
        }, Style.EMPTY);

        return changed[0] ? out : in;
    }

    /**
     * Also handles malformed server components that split a legacy marker and
     * its code (for example {@code "&"} and {@code "3Name"}) across siblings.
     * If a potential marker remains after the first conversion, reparses the
     * flattened text as a literal. This fallback can discard native styles,
     * including click and hover metadata, even if the remaining marker is literal.
     *
     * @param in source component, possibly null
     * @return converted component, with an empty component for null
     */
    public static Component convertLegacyCodesRobust(Component in) {
        Component converted = convertLegacyCodes(in);
        String flattened = converted.getString();
        if (!containsLegacyMarker(flattened)) return converted;
        return convertLegacyCodes(Component.literal(flattened));
    }

    /** Detects possible digit, letter or slash markers, not necessarily valid codes. */
    private static boolean containsLegacyMarker(String value) {
        if (value == null || value.length() < 2) return false;
        for (int i = 0; i + 1 < value.length(); i++) {
            char marker = value.charAt(i);
            if (marker != '&' && marker != '\u00A7') continue;
            char code = Character.toLowerCase(value.charAt(i + 1));
            if ((code >= '0' && code <= '9') || (code >= 'a' && code <= 'z') || code == '/') {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds styled literals for one segment. Reset and named color codes use
     * the base style; RGB codes change the current color. Unsupported letter
     * markers are consumed without applying a style.
     */
    private static MutableComponent parseLegacySegment(String s, Style base) {
        MutableComponent out = Component.empty();
        Style cur = base;
        StringBuilder buf = new StringBuilder();

        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);

            if (ch == '§' && i + 1 < s.length()) {
                char code = s.charAt(i + 1);

                if (!buf.isEmpty()) {
                    out.append(Component.literal(buf.toString()).setStyle(cur));
                    buf.setLength(0);
                }

                // Legacy RGB format: §x§R§R§G§G§B§B.
                if (code == 'x' || code == 'X') {
                    int j = i + 2;
                    StringBuilder hex = new StringBuilder(6);
                    boolean ok = true;
                    for (int k = 0; k < 6; k++) {
                        if (j + 1 >= s.length() || s.charAt(j) != '§') {
                            ok = false;
                            break;
                        }
                        char h = s.charAt(j + 1);
                        hex.append(h);
                        j += 2;
                    }
                    if (ok) {
                        try {
                            int rgb = Integer.parseInt(hex.toString(), 16);
                            cur = cur.withColor(TextColor.fromRgb(rgb));
                            i = j - 1; 
                            continue;
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }

                ChatFormatting fmt = ChatFormatting.getByCode(code);
                if (fmt != null) {
                    if (fmt == ChatFormatting.RESET) {
                        cur = base;
                    } else if (isColor(fmt)) {
                        // Vanilla color codes reset preceding text decorations.
                        cur = base.applyFormat(fmt);
                    } else {
                        cur = cur.applyFormat(fmt);
                    }
                    i++; 
                    continue;
                }

                char lowered = Character.toLowerCase(code);
                if (lowered == 'g') {
                    // Common Bedrock/plugin extension: Minecoin Gold.
                    cur = base.withColor(TextColor.fromRgb(0xDDD605));
                    i++;
                    continue;
                }
                if (lowered == '/') {
                    // Some scoreboards use &/ or §/ as an end/reset marker for custom color markup.
                    cur = base;
                    i++;
                    continue;
                }
                if (isPotentialLegacyCode(code)) {
                    // Do not leak unsupported plugin color tags like §h§/, §q§/, etc. into rendered text.
                    i++;
                    continue;
                }

                // Preserve an unknown section sign as literal text.
                buf.append('§');
                continue;
            }

            buf.append(ch);
        }

        if (buf.length() > 0) {
            out.append(Component.literal(buf.toString()).setStyle(cur));
        }
        return out;
    }

    /** Tests the vanilla enum range ending at WHITE; relies on its declaration order. */
    private static boolean isColor(ChatFormatting fmt) {
        return fmt.ordinal() <= ChatFormatting.WHITE.ordinal();
    }

    /**
     * Converts recognized ampersand markers to section-sign syntax. Both
     * compact RGB and six-pair RGB forms expand to the section-sign RGB form.
     * Null and empty input pass through; malformed RGB sequences fall through
     * to ordinary marker handling rather than being rejected as a unit.
     *
     * @param s raw text, possibly null
     * @return normalized text, or null if the input is null
     */
    public static String ampersandToSection(String s) {
        if (s == null || s.isEmpty()) return s;
        int first = s.indexOf('&');
        if (first < 0) return s;

        StringBuilder out = new StringBuilder(s.length()).append(s, 0, first);
        for (int i = first; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '&' && i + 1 < s.length()) {
                char code = s.charAt(i + 1);

                // Hex legacy: &#RRGGBB -> §x§R§R§G§G§B§B
                if (code == '#' && i + 7 < s.length()) {
                    boolean ok = true;
                    for (int k = i + 2; k < i + 8; k++) {
                        if (!isHex(s.charAt(k))) {
                            ok = false;
                            break;
                        }
                    }
                    if (ok) {
                        out.append('§').append('x');
                        for (int k = i + 2; k < i + 8; k++) {
                            out.append('§').append(s.charAt(k));
                        }
                        i += 7;
                        continue;
                    }
                }

                // Hex legacy: &x&R&R&G&G&B&B -> §x§R§R§G§G§B§B
                if ((code == 'x' || code == 'X') && i + 13 < s.length()) {
                    int j = i + 2;
                    boolean ok = true;
                    for (int k = 0; k < 6; k++) {
                        if (j + 1 >= s.length() || s.charAt(j) != '&' || !isHex(s.charAt(j + 1))) {
                            ok = false;
                            break;
                        }
                        j += 2;
                    }
                    if (ok) {
                        out.append('§').append('x');
                        for (int k = i + 3; k < j; k += 2) {
                            out.append('§').append(s.charAt(k));
                        }
                        i = j - 1;
                        continue;
                    }
                }

                if (isLegacyCode(code) || Character.toLowerCase(code) == 'g' || code == '/' || isPotentialLegacyCode(code)) {
                    out.append('§').append(code);
                    i++;
                    continue;
                }
            }
            out.append(ch);
        }
        return out.toString();
    }

    /** Recognizes vanilla single-character color, decoration and reset codes. */
    private static boolean isLegacyCode(char ch) {
        char c = Character.toLowerCase(ch);
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'k' && c <= 'o') || c == 'r';
    }

    /** Recognizes permissive letter and slash plugin markers, regardless of support. */
    private static boolean isPotentialLegacyCode(char ch) {
        char c = Character.toLowerCase(ch);
        return (c >= 'a' && c <= 'z') || c == '/';
    }

    /** Tests the hex alphabet after character-level lowercasing. */
    private static boolean isHex(char ch) {
        char c = Character.toLowerCase(ch);
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
    }
}
