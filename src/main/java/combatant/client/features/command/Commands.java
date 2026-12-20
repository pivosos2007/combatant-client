/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;

import java.util.List;

/** Brigadier builder helpers binding declarations to typed command actions. */
public final class Commands {
    private Commands() {
    }

    public static LiteralArgumentBuilder<CommandContext> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    public static <T> RequiredArgumentBuilder<CommandContext, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    public static <T> RequiredArgumentBuilder<CommandContext, T> argument(String name,
                                                                          ArgumentType<T> type,
                                                                          CommandSuggestions suggestions) {
        return suggests(argument(name, type), suggestions);
    }

    public static LiteralArgumentBuilder<CommandContext> executes(LiteralArgumentBuilder<CommandContext> builder,
                                                                  CommandAction action) {
        return builder.executes(context -> {
            action.execute(context.getSource());
            return 1;
        });
    }

    public static <T> RequiredArgumentBuilder<CommandContext, T> executes(RequiredArgumentBuilder<CommandContext, T> builder,
                                                                          CommandAction action) {
        return builder.executes(context -> {
            action.execute(context.getSource());
            return 1;
        });
    }

    public static <T> RequiredArgumentBuilder<CommandContext, T> suggests(RequiredArgumentBuilder<CommandContext, T> builder,
                                                                          CommandSuggestions suggestions) {
        if (suggestions == null) return builder;
        return builder.suggests((context, builderSuggestions) -> {
            List<String> values = suggestions.suggest(context.getSource(), builderSuggestions.getRemaining());
            if (values != null) {
                for (String value : values) {
                    if (value != null && !value.isBlank()) builderSuggestions.suggest(value);
                }
            }
            return builderSuggestions.buildFuture();
        });
    }
}
