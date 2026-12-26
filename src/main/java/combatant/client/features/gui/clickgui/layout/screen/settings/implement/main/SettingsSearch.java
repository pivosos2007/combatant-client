/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Pure search index and matcher for Main Settings sections and settings.
 * Queries are matched against human titles, stable ids, descriptions and option ids.
 */
public final class SettingsSearch {
    private SettingsSearch() { }

    public record SettingDoc(String id, String title, String description, List<String> options) { }

    public record SectionDoc(String id, String title, String description, List<SettingDoc> settings) {
        public SectionDoc(String id, String title, String description) {
            this(id, title, description, List.of());
        }
    }

    public record Match(String sectionId, String sectionTitle, String settingKey, String settingTitle,
                        String settingDescription, boolean sectionLevel, int rank) { }

    private record Ranked(Match match, int sectionLevelOrder, int sectionIndex, int settingIndex) { }

    public static final int NO_MATCH = Integer.MAX_VALUE;
    public static final int MAX_RESULTS = 120;

    public static List<Match> search(String rawQuery, List<SectionDoc> sections) {
        if (sections == null || sections.isEmpty()) return List.of();
        String lower = normalize(rawQuery);
        if (lower.isEmpty()) return List.of();
        String compactQuery = compact(lower);
        List<Ranked> ranked = new ArrayList<>();
        int sectionIndex = 0;
        for (SectionDoc section : sections) {
            if (section == null) continue;
            int sectionRank = bestRank(lower, compactQuery, section.title(), section.id(), section.description());
            if (sectionRank != NO_MATCH) {
                Match match = new Match(section.id(), section.title(), null, section.title(),
                        section.description(), true, sectionRank);
                ranked.add(new Ranked(match, 0, sectionIndex, -1));
            }
            int settingIndex = 0;
            if (section.settings() != null) {
                for (SettingDoc setting : section.settings()) {
                    if (setting == null) continue;
                    int rank = bestRank(lower, compactQuery, setting.title(), setting.id(), setting.description());
                    if (setting.options() != null) {
                        for (String option : setting.options()) {
                            if (option == null || option.isBlank()) continue;
                            int optionRank = rankOf(lower, compactQuery, option);
                            if (optionRank < rank) rank = optionRank;
                        }
                    }
                    if (rank != NO_MATCH) {
                        Match match = new Match(section.id(), section.title(), setting.id(), setting.title(),
                                setting.description(), false, rank);
                        ranked.add(new Ranked(match, 1, sectionIndex, settingIndex));
                    }
                    settingIndex++;
                }
            }
            sectionIndex++;
        }
        ranked.sort(Comparator
                .comparingInt((Ranked entry) -> entry.match().rank())
                .thenComparingInt(Ranked::sectionLevelOrder)
                .thenComparingInt(Ranked::sectionIndex)
                .thenComparingInt(Ranked::settingIndex));
        int limit = Math.min(ranked.size(), MAX_RESULTS);
        List<Match> out = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) out.add(ranked.get(i).match());
        return List.copyOf(out);
    }

    /** 0 = exact, 1 = prefix, 2 = substring, 3 = compact substring, 4 = subsequence, {@link #NO_MATCH} otherwise. */
    public static int rankOf(String lowerQuery, String compactQuery, String rawCandidate) {
        if (lowerQuery == null || lowerQuery.isEmpty() || rawCandidate == null) return NO_MATCH;
        String candidate = rawCandidate.toLowerCase(Locale.ROOT).trim();
        if (candidate.isEmpty()) return NO_MATCH;
        if (candidate.equals(lowerQuery)) return 0;
        if (candidate.startsWith(lowerQuery)) return 1;
        if (candidate.contains(lowerQuery)) return 2;
        if (compactQuery == null || compactQuery.isEmpty()) return NO_MATCH;
        String compactCandidate = compact(candidate);
        if (compactCandidate.isEmpty()) return NO_MATCH;
        if (compactCandidate.equals(compactQuery)) return 2;
        if (compactCandidate.contains(compactQuery)) return 3;
        return isSubsequence(compactQuery, compactCandidate) ? 4 : NO_MATCH;
    }

    private static int bestRank(String lowerQuery, String compactQuery, String... candidates) {
        int best = NO_MATCH;
        if (candidates == null) return best;
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) continue;
            // Multi-word fields are also tested as separate words so "swap policy" can match "Inventory swap policy".
            String normalized = normalize(candidate);
            int rank = rankOf(lowerQuery, compactQuery, normalized);
            if (rank < best) best = rank;
            if (best == 0) return 0;
        }
        return best;
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String compact(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ' ' || c == '_' || c == '-' || c == '.' || c == '/' || c == ':') continue;
            out.append(c);
        }
        return out.toString();
    }

    private static boolean isSubsequence(String needle, String haystack) {
        int i = 0;
        for (int j = 0; j < haystack.length() && i < needle.length(); j++) {
            if (needle.charAt(i) == haystack.charAt(j)) i++;
        }
        return i == needle.length();
    }
}
