/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.domain.ModuleDescriptor;
import combatant.client.features.gui.domain.ModuleSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Stable module search over ids, aliases and grouping metadata; presentation still resolves localized labels. */
public final class SearchModulesUseCase {

    public List<ModuleSnapshot> search(String query, List<ModuleSnapshot> modules) {
        Objects.requireNonNull(modules, "modules");
        String needle = query == null ? "" : normalize(query);
        if (needle.isEmpty()) return List.copyOf(modules);
        String compactNeedle = compact(query);
        List<ModuleSnapshot> out = new ArrayList<>();
        for (ModuleSnapshot module : modules) {
            if (module == null) continue;
            if (matches(module, needle, compactNeedle)) out.add(module);
        }
        return List.copyOf(out);
    }

    public static String matchingAlias(ModuleDescriptor descriptor, String query) {
        if (query == null || query.isBlank()) return "";
        String needle = normalize(query);
        String compactNeedle = compact(query);
        String best = "";
        int rank = Integer.MAX_VALUE;
        for (String alias : descriptor.aliases()) {
            if (!matchesToken(alias, needle, compactNeedle)) continue;
            String candidate = compact(alias);
            int next = candidate.equals(compactNeedle) ? 0 : candidate.startsWith(compactNeedle) ? 1 : 2;
            if (next < rank || next == rank && alias.length() < best.length()) {
                best = alias;
                rank = next;
            }
        }
        return best;
    }

    private static boolean matches(ModuleSnapshot module, String needle, String compactNeedle) {
        ModuleDescriptor descriptor = module.descriptor();
        if (matchesToken(descriptor.displayName(), needle, compactNeedle)
                || matchesToken(descriptor.id(), needle, compactNeedle)) return true;
        for (String alias : descriptor.aliases()) {
            if (matchesToken(alias, needle, compactNeedle)) return true;
        }
        for (String token : List.of(descriptor.categoryId(), descriptor.subcategoryId(),
                descriptor.subcategoryKey(), descriptor.descriptionKey() == null ? "" : descriptor.descriptionKey())) {
            if (matchesToken(token, needle, compactNeedle)) return true;
        }
        return false;
    }

    private static boolean matchesToken(String token, String needle, String compactNeedle) {
        if (token == null || token.isBlank()) return false;
        String normalized = normalize(token);
        return normalized.contains(needle) || compact(token).contains(compactNeedle);
    }

    private static String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
    }

    private static String compact(String value) {
        return value == null ? "" : normalize(value).replace(" ", "");
    }
}
