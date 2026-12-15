/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Heuristic extraction of ASCII nickname candidates from legacy-formatted chat text.
 * Candidates are not verified player identities; server-specific tags can be mistaken for names.
 */
public enum ChatNameUtil {
    ;

    /**
     * Returns the first candidate in input order, or an empty string when none is found.
     *
     * @param line raw chat text, or null
     * @return first normalized candidate, retaining its original case
     */
    public static String extractNick(String line) {
        List<String> nicks = extractNicks(line);
        return nicks.isEmpty() ? "" : nicks.get(0);
    }

    /**
     * Strips legacy formatting and scans before the first message delimiter ({@code >},
     * {@code :} or {@code »}), including delimiters inside tags. Skips leading bracketed
     * tags and star separators; an unclosed leading bracket terminates the scan.
     * Candidates are deduplicated case-insensitively in encounter order.
     *
     * @param line raw chat text, or null
     * @return normalized candidates; the list may be mutable, so callers must not rely on mutability
     */
    public static List<String> extractNicks(String line) {
        if (line == null) return Collections.emptyList();

        String s = LegacyTextUtil.stripLegacy(line).strip();
        if (s.isEmpty()) return Collections.emptyList();

        int delim = findFirstDelimiter(s);
        if (delim >= 0) {
            s = s.substring(0, delim);
        }

        List<String> result = new ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            if (i >= s.length()) break;

            char ch = s.charAt(i);
            if (ch == '[') {
                int end = s.indexOf(']', i + 1);
                if (end < 0) break;
                i = end + 1;
                continue; 
            }
            if (ch == '*') { 
                i++;
                continue;
            }

            int start = i;
            while (i < s.length() && !Character.isWhitespace(s.charAt(i))) i++;
            String token = s.substring(start, i);
            token = cutAtSpecial(token);

            String cleaned = normalizeNickCandidate(token);
            if (hasNickLength(cleaned) && !containsIgnoreCase(result, cleaned)) {
                result.add(cleaned);
            }
        }
        return result;
    }

    /**
     * Tests whether filtering out non-ASCII nickname characters leaves 3 to 32 characters.
     * This is not a strict validation of the original token.
     *
     * @param token candidate, or null
     * @return whether the filtered candidate has the accepted length
     */
    public static boolean isNickLike(String token) {
        return hasNickLength(normalizeNickCandidate(token));
    }

    /**
     * Removes everything except ASCII letters, digits and underscore, retaining case and order.
     *
     * @param token candidate, or null
     * @return filtered text, empty for null input
     */
    public static String normalizeNickCandidate(String token) {
        if (token == null) return "";
        StringBuilder filtered = null;
        for (int i = 0; i < token.length(); i++) {
            char ch = token.charAt(i);
            if (isNickCharacter(ch)) {
                if (filtered != null) filtered.append(ch);
            } else if (filtered == null) {
                filtered = new StringBuilder(token.length());
                filtered.append(token, 0, i);
            }
        }
        return filtered == null ? token : filtered.toString();
    }

    /** Checks the length of an already filtered candidate. */
    private static boolean hasNickLength(String token) {
        return token.length() >= 3 && token.length() <= 32;
    }

    /** Accepts exactly the ASCII characters permitted by the nickname heuristic. */
    private static boolean isNickCharacter(char ch) {
        return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z')
                || (ch >= '0' && ch <= '9') || ch == '_';
    }

    /** Returns the earliest message delimiter index, or -1 if none is present. */
    private static int findFirstDelimiter(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '>' || ch == ':' || ch == '»') return i;
        }
        return -1;
    }

    /** Removes the suffix beginning at the first attached bracket or star. */
    private static String cutAtSpecial(String token) {
        int cut = token.length();
        int bracket = token.indexOf('[');
        int star = token.indexOf('*');
        if (bracket >= 0) cut = Math.min(cut, bracket);
        if (star >= 0) cut = Math.min(cut, star);
        if (cut < token.length()) {
            return token.substring(0, cut);
        }
        return token;
    }

    /** Checks whether a candidate's spelling already occurs, ignoring case. */
    private static boolean containsIgnoreCase(List<String> list, String nick) {
        for (String s : list) {
            if (s.equalsIgnoreCase(nick)) return true;
        }
        return false;
    }
}
