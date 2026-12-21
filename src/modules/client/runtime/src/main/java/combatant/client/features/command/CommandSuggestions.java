/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@FunctionalInterface
public interface CommandSuggestions {
    List<String> suggest(CommandContext context, String token);

    static List<String> matching(String token, Collection<String> values) {
        String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
        Set<String> out = new LinkedHashSet<>();
        if (values == null) return List.of();
        for (String value : values) {
            if (value == null || value.isBlank()) continue;
            if (lower.isEmpty() || value.toLowerCase(Locale.ROOT).startsWith(lower)) out.add(value);
        }
        return List.copyOf(out);
    }

    static CommandSuggestions of(String... values) {
        List<String> choices = List.of(values);
        return (ctx, token) -> matching(token, choices);
    }

    static CommandSuggestions choices(Collection<String> values) {
        List<String> choices = values == null ? List.of() : List.copyOf(values);
        return (ctx, token) -> matching(token, choices);
    }

    static CommandSuggestions modules() {
        return (ctx, token) -> matching(token, ModuleManager.getModules().stream()
                .map(Module::name)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList());
    }

    static CommandSuggestions players() {
        return (ctx, token) -> new ArrayList<>(CommandArguments.suggestPlayers(ctx.mc(), token));
    }

    static CommandSuggestions bindChords() {
        return (ctx, token) -> {
            if (token == null || token.isBlank()) {
                return List.of("NONE", "R", "V", "LEFT_CTRL+R");
            }
            String upper = token.trim().toUpperCase(Locale.ROOT);
            int plus = upper.lastIndexOf('+');
            String prefix = plus >= 0 ? upper.substring(0, plus + 1) : "";
            String part = plus >= 0 ? upper.substring(plus + 1) : upper;
            List<String> matches = new ArrayList<>();
            if (plus < 0 && "NONE".startsWith(part)) matches.add("NONE");
            for (String canonical : combatant.client.input.InputKeyCatalog.canonicalNames()) {
                if (part.isEmpty() || canonical.startsWith(part)) matches.add(prefix + canonical);
            }
            return matches;
        };
    }
}
