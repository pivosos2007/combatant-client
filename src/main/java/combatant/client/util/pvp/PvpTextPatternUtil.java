/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp;

import combatant.client.util.text.LegacyTextUtil;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

enum PvpTextPatternUtil {
    ;

    static final int MAX_CACHED_PATTERNS = 256;

    private static final Map<String, CompiledPattern> PATTERN_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, CompiledPattern>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CompiledPattern> eldest) {
                    return size() > MAX_CACHED_PATTERNS;
                }
            });

    private static final Match EMPTY_MATCH = new Match(null, null, null);

    private record CompiledPattern(Pattern pattern, int opponent, int seconds, int time, int hp, int health) {
        private static final CompiledPattern INVALID = new CompiledPattern(null, 0, 0, 0, 0, 0);

        Match extract(Matcher matcher) {
            if (matcher.groupCount() == 0) return EMPTY_MATCH;
            return new Match(firstGroup(matcher, opponent, 1),
                    parseFloat(firstGroup(matcher, seconds, time)),
                    parseInt(firstGroup(matcher, hp, health)));
        }
    }

    static String normalize(String raw) {
        if (raw == null) return "";
        String msg = LegacyTextUtil.stripLegacy(raw);
        return msg == null ? "" : msg.trim();
    }

    static boolean matchesAny(String raw, Iterable<String> patterns) {
        return matchesAnyNormalized(normalize(raw), patterns);
    }

    static Match match(String raw, Iterable<String> patterns) {
        return matchNormalized(normalize(raw), patterns);
    }

    static boolean matchesAnyNormalized(String normalized, Iterable<String> patterns) {
        return matchNormalized(normalized, patterns, false) != null;
    }

    static Match matchNormalized(String normalized, Iterable<String> patterns) {
        return matchNormalized(normalized, patterns, true);
    }

    private static Match matchNormalized(String normalized, Iterable<String> patterns, boolean extract) {
        if (normalized == null || normalized.isBlank() || patterns == null) return null;

        for (String line : patterns) {
            String pattern = normalizePattern(line);
            if (pattern == null) continue;
            CompiledPattern compiled = PATTERN_CACHE.computeIfAbsent(pattern, PvpTextPatternUtil::compileUncached);
            if (compiled == CompiledPattern.INVALID) continue;
            Matcher matcher = compiled.pattern().matcher(normalized);
            if (matcher.find()) return extract ? compiled.extract(matcher) : EMPTY_MATCH;
        }

        return null;
    }

    private static CompiledPattern compileUncached(String pattern) {
        try {
            Pattern compiled = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            // Group zero is the entire match, so it can mark an absent named capture.
            Map<String, Integer> groups = compiled.namedGroups();
            return new CompiledPattern(compiled, groups.getOrDefault("opponent", 0),
                    groups.getOrDefault("seconds", 0), groups.getOrDefault("time", 0),
                    groups.getOrDefault("hp", 0), groups.getOrDefault("health", 0));
        } catch (PatternSyntaxException ignored) {
            return CompiledPattern.INVALID;
        }
    }

    static int cachedPatternCount() {
        return PATTERN_CACHE.size();
    }

    static void clearPatternCache() {
        PATTERN_CACHE.clear();
    }

    private static String normalizePattern(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        return s;
    }

    private static String firstGroup(Matcher matcher, int primary, int fallback) {
        String value = group(matcher, primary);
        return value != null || primary == fallback ? value : group(matcher, fallback);
    }

    private static String group(Matcher matcher, int index) {
        if (index == 0) return null;
        String value = matcher.group(index);
        if (value == null) return null;
        value = value.trim();
        return value.isBlank() ? null : value;
    }

    private static Float parseFloat(String raw) {
        if (raw == null) return null;
        try {
            return Float.parseFloat(raw.replace(',', '.'));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Integer parseInt(String raw) {
        if (raw == null) return null;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static Set<String> linkedSet(String... patterns) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (patterns != null) {
            for (String pattern : patterns) {
                if (pattern != null && !pattern.isBlank()) out.add(pattern);
            }
        }
        return out;
    }

    record Match(String opponentName, Float secondsLeft, Integer opponentHealth) {
    }
}
