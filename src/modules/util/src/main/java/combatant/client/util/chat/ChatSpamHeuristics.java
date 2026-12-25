/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.chat;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.network.chat.Component;

import java.util.Objects;

/**
 * Visible-text comparison and noise heuristics shared by chat storage and filtering.
 * Classification is based on character statistics, not sender identity or semantic content;
 * legitimate text, including links or text in other scripts, can match the noise rules.
 */
public enum ChatSpamHeuristics {
    ;

    private static final int MIN_NOISE_LENGTH = 16;
    private static final int LONG_TOKEN_LENGTH = 32;
    private static final int MAX_REPEAT_RUN = 8;

    /**
     * Compares components by identity, component equality, then case-sensitive visible text
     * with whitespace collapsed. The text fallback disregards component styles and events.
     *
     * @return whether either comparison matches; two {@code null} references also match
     */
    public static boolean sameMessage(Component first, Component second) {
        if (first == second) return true;
        if (first == null || second == null) return false;
        if (Objects.equals(first, second)) return true;
        return sameVisibleText(first.getString(), second.getString());
    }

    /**
     * Classifies the component's flattened text, without inspecting its style or metadata.
     *
     * @return whether a noise rule matches; {@code false} for {@code null}
     */
    public static boolean isLikelyGibberish(Component component) {
        return component != null && isLikelyGibberish(component.getString());
    }

    /**
     * Tests trimmed text for controls, repeated characters or prefixes, combining marks,
     * symbol density, Latin/Cyrillic alternation and long low-vowel tokens.
     * Character statistics use Unicode code points; the initial length gate and repeated-prefix
     * check use UTF-16 offsets. The vowel set covers only selected Latin and Cyrillic letters.
     *
     * @param raw visible text, possibly {@code null}
     * @return whether any noise heuristic matches, not a definitive spam classification
     */
    public static boolean isLikelyGibberish(String raw) {
        if (raw == null) return false;
        String text = raw.strip();
        if (text.length() < MIN_NOISE_LENGTH) return false;

        int codePoints = 0;
        int letters = 0;
        int digits = 0;
        int whitespace = 0;
        int punctuationOrSymbols = 0;
        int combining = 0;
        int controls = 0;
        int vowels = 0;
        int maxRun = 0;
        int run = 0;
        int previous = -1;
        int latin = 0;
        int cyrillic = 0;
        int scriptSwitches = 0;
        Character.UnicodeScript lastLetterScript = null;

        int longestToken = 0;
        int currentToken = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            codePoints++;

            if (cp == previous) {
                run++;
            } else {
                previous = cp;
                run = 1;
            }
            maxRun = Math.max(maxRun, run);

            int type = Character.getType(cp);
            if (Character.isISOControl(cp) && !Character.isWhitespace(cp)) {
                controls++;
            }
            if (type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                combining++;
            }

            if (Character.isLetter(cp)) {
                letters++;
                currentToken++;
                Character.UnicodeScript script = Character.UnicodeScript.of(cp);
                if (script == Character.UnicodeScript.LATIN) latin++;
                if (script == Character.UnicodeScript.CYRILLIC) cyrillic++;
                if ((script == Character.UnicodeScript.LATIN || script == Character.UnicodeScript.CYRILLIC)
                        && lastLetterScript != null && script != lastLetterScript) {
                    scriptSwitches++;
                }
                if (script == Character.UnicodeScript.LATIN || script == Character.UnicodeScript.CYRILLIC) {
                    lastLetterScript = script;
                }
                if (isVowel(cp)) vowels++;
            } else if (Character.isDigit(cp)) {
                digits++;
                currentToken++;
            } else if (Character.isWhitespace(cp)) {
                whitespace++;
                longestToken = Math.max(longestToken, currentToken);
                currentToken = 0;
            } else {
                punctuationOrSymbols++;
                currentToken++;
            }
        }
        longestToken = Math.max(longestToken, currentToken);
        if (codePoints <= 0) return false;

        if (controls > 0) return true;
        if (maxRun >= MAX_REPEAT_RUN) return true;
        if (combining >= 8 && combining * 3 >= codePoints) return true;

        int visible = Math.max(1, codePoints - whitespace);
        if (visible >= 16 && punctuationOrSymbols * 100 >= visible * 72) return true;

        // Mixed-script garbage such as rapid Cyrillic/Latin homoglyph alternation. Normal names
        // containing one or two foreign characters do not reach this threshold.
        if (latin >= 6 && cyrillic >= 6 && scriptSwitches >= 8) return true;

        // Long random-looking alpha/alphanumeric blobs. Keep the threshold high so UUIDs, short
        // hashes, ordinary URLs and player names are not filtered.
        if (longestToken >= LONG_TOKEN_LENGTH && letters >= 20) {
            float vowelRatio = vowels / (float) letters;
            float alphaNumRatio = (letters + digits) / (float) visible;
            if (alphaNumRatio >= 0.86f && vowelRatio <= 0.08f
                    && distinctRatio(text, visible) >= 0.36f) {
                return true;
            }
        }

        return hasRepeatedShortPattern(text);
    }

    /**
     * Counts distinct lower-cased code points only after the other long-token gates pass.
     * Whitespace remains part of the numerator, as in the original heuristic.
     */
    private static float distinctRatio(String text, int visible) {
        IntOpenHashSet distinct = new IntOpenHashSet();
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            distinct.add(Character.toLowerCase(cp));
        }
        return distinct.size() / (float) visible;
    }

    /**
     * Tests case-insensitive repetitions of a leading UTF-16 substring after removing ASCII
     * spaces and tabs. A nonmatching suffix does not invalidate a sufficiently repeated prefix.
     */
    private static boolean hasRepeatedShortPattern(String text) {
        String compact = text.replace(" ", "").replace("\t", "");
        if (compact.length() < 18) return false;
        int maxPattern = Math.min(12, compact.length() / 5);
        for (int patternLength = 1; patternLength <= maxPattern; patternLength++) {
            int repeats = 1;
            for (int offset = patternLength; offset + patternLength <= compact.length(); offset += patternLength) {
                if (compact.regionMatches(true, 0, compact, offset, patternLength)) {
                    repeats++;
                } else {
                    break;
                }
            }
            if (repeats >= 5 && repeats * patternLength >= 18) return true;
        }
        return false;
    }

    /** Tests the detector's fixed Latin/Cyrillic vowel set after simple Unicode lowercasing. */
    private static boolean isVowel(int cp) {
        return switch (Character.toLowerCase(cp)) {
            case 'a', 'e', 'i', 'o', 'u', 'y',
                    'а', 'е', 'ё', 'и', 'о', 'у', 'ы', 'э', 'ю', 'я' -> true;
            default -> false;
        };
    }

    /** Compare collapsed whitespace in place, ignoring leading and trailing runs. */
    private static boolean sameVisibleText(String left, String right) {
        if (left == null) left = "";
        if (right == null) right = "";
        int i = skipWhitespace(left, 0);
        int j = skipWhitespace(right, 0);
        while (i < left.length() && j < right.length()) {
            int a = left.codePointAt(i);
            int b = right.codePointAt(j);
            if (Character.isWhitespace(a)) {
                if (!Character.isWhitespace(b)) return false;
                i = skipWhitespace(left, i);
                j = skipWhitespace(right, j);
            } else {
                if (a != b) return false;
                i += Character.charCount(a);
                j += Character.charCount(b);
            }
        }
        return skipWhitespace(left, i) == left.length() && skipWhitespace(right, j) == right.length();
    }

    private static int skipWhitespace(String text, int index) {
        while (index < text.length()) {
            int cp = text.codePointAt(index);
            if (!Character.isWhitespace(cp)) break;
            index += Character.charCount(cp);
        }
        return index;
    }
}
