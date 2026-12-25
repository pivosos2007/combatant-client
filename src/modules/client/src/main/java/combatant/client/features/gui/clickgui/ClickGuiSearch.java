/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui;

import combatant.client.util.text.SingleLineTextInput;

import java.util.Locale;

// TODO: Keep query/filtering logic as a feature model; bind it to reusable search controls and preserve existing search semantics without owning presentation geometry.
public enum ClickGuiSearch {
    ;

    /** Quick filter pills applied on top of text search in the modules menu. */
    public enum FilterMode {
        ALL,
        ENABLED,
        BOUND;

        public FilterMode next() {
            return switch (this) {
                case ALL -> ENABLED;
                case ENABLED -> BOUND;
                case BOUND -> ALL;
            };
        }
    }

    private static boolean active = false;
    private static final SingleLineTextInput INPUT = new SingleLineTextInput(64);
    private static FilterMode filterMode = FilterMode.ALL;
    private static String cachedRawQuery = "";
    private static String cachedLowerQuery = "";
    private static String cachedCompactQuery = "";
    private static long queryVersion = 1L;
    private static long filterVersion = 1L;

    public static boolean isActive() {
        return active;
    }

    /** Focuses search without wiping the current query or filter mode. */
    public static void focus() {
        active = true;
    }

    public static void setActive(boolean v) {
        active = v;
        if (!v) {
            INPUT.clear();
            syncQueryCache();
        }
    }

    /** Clears only the query text while preserving keyboard focus and filter mode. */
    public static void clearQuery() {
        if (!INPUT.text().isEmpty()) {
            INPUT.clear();
            syncQueryCache();
        }
    }

    /** Removes keyboard focus but keeps the current query/filter intact. */
    public static void unfocus() {
        active = false;
        INPUT.unfocus();
    }

    /** Clears keyboard focus, the current query, and resets the quick filter to ALL. */
    public static void deactivate() {
        active = false;
        INPUT.unfocus();
        INPUT.clear();
        if (filterMode != FilterMode.ALL) {
            filterMode = FilterMode.ALL;
            filterVersion++;
        }
        syncQueryCache();
    }

    public static FilterMode filterMode() {
        return filterMode;
    }

    public static void setFilterMode(FilterMode mode) {
        FilterMode next = mode == null ? FilterMode.ALL : mode;
        if (filterMode != next) {
            filterMode = next;
            filterVersion++;
        }
    }

    public static void cycleFilterMode() {
        setFilterMode(filterMode.next());
    }

    public static boolean hasFilter() {
        return filterMode != FilterMode.ALL;
    }

    public static boolean hasQuery() {
        syncQueryCache();
        return !cachedRawQuery.isBlank();
    }

    /** True when either a text query or a quick filter (Active/Bound) is applied. */
    public static boolean hasCriteria() {
        return hasQuery() || hasFilter();
    }

    /** Monotonic version incremented whenever the normalized query text changes. */
    public static long queryVersion() {
        syncQueryCache();
        return queryVersion;
    }

    /** Monotonic version incremented whenever the quick filter mode changes. */
    public static long filterVersion() {
        return filterVersion;
    }

    public static String getText() {
        syncQueryCache();
        return cachedRawQuery;
    }

    public static SingleLineTextInput editor() { return INPUT; }

    public static void append(char c) {
        INPUT.type(c);
        syncQueryCache();
    }

    static void appendCodePoint(int codePoint) {
        INPUT.insert(Character.toString(codePoint));
        syncQueryCache();
    }

    public static void backspace() {
        INPUT.backspace();
        syncQueryCache();
    }

    public static boolean keyPressed(int keyCode, int shortcutKey, int modifiers) {
        boolean handled = INPUT.keyPressed(keyCode, shortcutKey, modifiers);
        syncQueryCache();
        return handled;
    }

    public static boolean matchesState(boolean enabled, boolean bound) {
        return switch (filterMode) {
            case ALL -> true;
            case ENABLED -> enabled;
            case BOUND -> bound;
        };
    }

    public static boolean matches(String moduleName) {
        syncQueryCache();
        if (cachedRawQuery.isEmpty()) return true;
        return matchRankInternal(moduleName, cachedLowerQuery, cachedCompactQuery) != Integer.MAX_VALUE;
    }

    public static boolean matches(String moduleName, Iterable<String> aliases) {
        syncQueryCache();
        if (cachedRawQuery.isEmpty()) return true;
        if (matchRankInternal(moduleName, cachedLowerQuery, cachedCompactQuery) != Integer.MAX_VALUE) return true;
        return matchingAliasInternal(aliases, cachedLowerQuery, cachedCompactQuery) != null;
    }

    /**
     * Returns the alias that best explains why the current query matched a module.
     * The original spelling is preserved for presentation in search results.
     */
    public static String matchingAlias(Iterable<String> aliases) {
        syncQueryCache();
        if (cachedRawQuery.isBlank() || aliases == null) return null;
        return matchingAliasInternal(aliases, cachedLowerQuery, cachedCompactQuery);
    }

    /** Match rank for sorting or tie-breaking: 0=exact, 1=prefix, 2=contains, 3=fuzzy subsequence, MAX=no match. */
    public static int rank(String candidate) {
        syncQueryCache();
        if (cachedRawQuery.isEmpty()) return 0;
        return matchRankInternal(candidate, cachedLowerQuery, cachedCompactQuery);
    }

    /** Best match rank across primary name and aliases. */
    public static int rank(String moduleName, Iterable<String> aliases) {
        syncQueryCache();
        if (cachedRawQuery.isEmpty()) return 0;
        int best = matchRankInternal(moduleName, cachedLowerQuery, cachedCompactQuery);
        if (aliases == null || best == 0) return best;
        for (String alias : aliases) {
            int r = matchRankInternal(alias, cachedLowerQuery, cachedCompactQuery);
            if (r < best) {
                best = r;
                if (best == 0) break;
            }
        }
        return best;
    }

    private static void syncQueryCache() {
        String current = INPUT.text();
        if (current == null) current = "";
        if (current == cachedRawQuery || current.equals(cachedRawQuery)) {
            return;
        }
        cachedRawQuery = current;
        cachedLowerQuery = current.toLowerCase(Locale.ROOT);
        cachedCompactQuery = stripSeparators(cachedLowerQuery);
        queryVersion++;
    }

    private static String matchingAliasInternal(Iterable<String> aliases, String lowerQuery, String compactQuery) {
        if (aliases == null) return null;
        String best = null;
        int bestRank = Integer.MAX_VALUE;
        int bestLength = Integer.MAX_VALUE;
        for (String alias : aliases) {
            int rank = matchRankInternal(alias, lowerQuery, compactQuery);
            if (rank == Integer.MAX_VALUE) continue;
            int length = alias.length();
            if (rank < bestRank || (rank == bestRank && length < bestLength)) {
                best = alias;
                bestRank = rank;
                bestLength = length;
            }
        }
        return best;
    }

    /**
     * Zero-allocation matching & ranking against pre-normalized query strings.
     * Ignores ' ', '_' and '-' for compact comparison and falls back to ordered
     * subsequence matching when the compact query has at least 2 characters.
     */
    static int matchRankInternal(String candidate, String lowerQuery, String compactQuery) {
        if (candidate == null || candidate.isBlank()) return Integer.MAX_VALUE;
        int qLen = lowerQuery.length();
        int cqLen = compactQuery.length();
        if (qLen == 0) return 0;

        if (equalsIgnoreCaseDirect(candidate, lowerQuery)) return 0;
        if (cqLen > 0 && equalsCompact(candidate, compactQuery)) return 0;
        if (startsWithIgnoreCaseDirect(candidate, lowerQuery)) return 1;
        if (cqLen > 0 && startsWithCompact(candidate, compactQuery)) return 1;
        if (containsIgnoreCaseDirect(candidate, lowerQuery)) return 2;
        if (cqLen > 0 && containsCompact(candidate, compactQuery)) return 2;
        if (cqLen >= 2 && isSubsequenceCompact(candidate, compactQuery)) return 3;
        return Integer.MAX_VALUE;
    }

    private static boolean isSeparator(char ch) {
        return ch == ' ' || ch == '_' || ch == '-';
    }

    private static String stripSeparators(String lower) {
        int len = lower.length();
        int firstSep = -1;
        for (int i = 0; i < len; i++) {
            if (isSeparator(lower.charAt(i))) {
                firstSep = i;
                break;
            }
        }
        if (firstSep < 0) return lower;
        StringBuilder sb = new StringBuilder(len - 1);
        sb.append(lower, 0, firstSep);
        for (int i = firstSep + 1; i < len; i++) {
            char ch = lower.charAt(i);
            if (!isSeparator(ch)) sb.append(ch);
        }
        return sb.toString();
    }

    private static boolean equalsIgnoreCaseDirect(String candidate, String lowerQuery) {
        int len = candidate.length();
        if (len != lowerQuery.length()) return false;
        for (int i = 0; i < len; i++) {
            if (Character.toLowerCase(candidate.charAt(i)) != lowerQuery.charAt(i)) return false;
        }
        return true;
    }

    private static boolean startsWithIgnoreCaseDirect(String candidate, String lowerQuery) {
        int qLen = lowerQuery.length();
        if (candidate.length() < qLen) return false;
        for (int i = 0; i < qLen; i++) {
            if (Character.toLowerCase(candidate.charAt(i)) != lowerQuery.charAt(i)) return false;
        }
        return true;
    }

    private static boolean containsIgnoreCaseDirect(String candidate, String lowerQuery) {
        int cLen = candidate.length();
        int qLen = lowerQuery.length();
        if (qLen > cLen) return false;
        char first = lowerQuery.charAt(0);
        int limit = cLen - qLen;
        for (int i = 0; i <= limit; i++) {
            if (Character.toLowerCase(candidate.charAt(i)) != first) continue;
            boolean match = true;
            for (int j = 1; j < qLen; j++) {
                if (Character.toLowerCase(candidate.charAt(i + j)) != lowerQuery.charAt(j)) {
                    match = false;
                    break;
                }
            }
            if (match) return true;
        }
        return false;
    }

    private static boolean equalsCompact(String candidate, String compactQuery) {
        int cLen = candidate.length();
        int cqLen = compactQuery.length();
        int qi = 0;
        for (int ci = 0; ci < cLen; ci++) {
            char ch = candidate.charAt(ci);
            if (isSeparator(ch)) continue;
            if (qi >= cqLen || Character.toLowerCase(ch) != compactQuery.charAt(qi)) return false;
            qi++;
        }
        return qi == cqLen;
    }

    private static boolean startsWithCompact(String candidate, String compactQuery) {
        int cLen = candidate.length();
        int cqLen = compactQuery.length();
        int qi = 0;
        for (int ci = 0; ci < cLen && qi < cqLen; ci++) {
            char ch = candidate.charAt(ci);
            if (isSeparator(ch)) continue;
            if (Character.toLowerCase(ch) != compactQuery.charAt(qi)) return false;
            qi++;
        }
        return qi == cqLen;
    }

    private static boolean containsCompact(String candidate, String compactQuery) {
        int cLen = candidate.length();
        int cqLen = compactQuery.length();
        char first = compactQuery.charAt(0);
        for (int start = 0; start < cLen; start++) {
            char sc = candidate.charAt(start);
            if (isSeparator(sc) || Character.toLowerCase(sc) != first) continue;
            int qi = 1;
            int ci = start + 1;
            while (ci < cLen && qi < cqLen) {
                char ch = candidate.charAt(ci++);
                if (isSeparator(ch)) continue;
                if (Character.toLowerCase(ch) != compactQuery.charAt(qi)) break;
                qi++;
            }
            if (qi == cqLen) return true;
        }
        return false;
    }

    private static boolean isSubsequenceCompact(String candidate, String compactQuery) {
        int cLen = candidate.length();
        int cqLen = compactQuery.length();
        int qi = 0;
        for (int ci = 0; ci < cLen && qi < cqLen; ci++) {
            char ch = candidate.charAt(ci);
            if (isSeparator(ch)) continue;
            if (Character.toLowerCase(ch) == compactQuery.charAt(qi)) qi++;
        }
        return qi == cqLen;
    }
}
