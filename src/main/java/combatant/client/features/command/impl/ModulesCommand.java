/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import combatant.client.features.module.ModuleText;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;

@CommandInfo(
        id = "modules",
        aliases = {"modulelist", "mods"},
        descriptionKey = "command.modules.description"
)
public final class ModulesCommand implements ClientCommand {
    private static final int PAGE_SIZE = 10;
    private static final List<String> FILTERS = List.of(
            "all", "enabled", "combat", "movement", "player", "visuals", "misc"
    );

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        RequiredArgumentBuilder<CommandContext, String> filter = executes(
                argument("filter", CommandArguments.choice(FILTERS), CommandSuggestions.choices(FILTERS)),
                this::show);
        filter.then(executes(argument("page", CommandArguments.integer()), this::show));
        return executes(root, this::show).then(filter);
    }

    private void show(CommandContext ctx) {
        String filter = ctx.string("filter") == null ? "all" : ctx.string("filter");
        int page = ctx.integer("page", 1);
        List<Module> modules = CommandArguments.sortedModules().stream()
                .filter(module -> accepts(module, filter))
                .toList();
        int pages = Math.max(1, (modules.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        page = Math.max(1, Math.min(page, pages));
        int from = Math.min(modules.size(), (page - 1) * PAGE_SIZE);
        int to = Math.min(modules.size(), from + PAGE_SIZE);

        MutableComponent message = Component.literal("Modules " + filter + " (" + modules.size() + ") - " + page + "/" + pages)
                .withStyle(style -> style.withBold(true).withColor(0xFF7EC8FF));
        for (int i = from; i < to; i++) {
            Module module = modules.get(i);
            int color = module.isEnabled() ? 0xFF70E0A0 : 0xFF9AA7B5;
            message.append(Component.literal("\n "));
            message.append(Component.literal(ModuleText.displayName(module))
                    .withStyle(style -> style
                            .withColor(color)
                            .withClickEvent(new ClickEvent.RunCommand("@toggle " + module.name()))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal(
                                    ModuleText.description(module) + "\nClick to toggle\nID: " + module.name())))));
            message.append(Component.literal(" [" + (module.isEnabled() ? "ON" : "OFF") + "]")
                    .withStyle(style -> style.withColor(color)));
        }
        if (pages > 1) {
            message.append(Component.literal("\n"));
            if (page > 1) message.append(pageButton("<", filter, page - 1));
            message.append(Component.literal("  page " + page + "/" + pages + "  "));
            if (page < pages) message.append(pageButton(">", filter, page + 1));
        }
        CommandOutput.send(message);
    }

    private static boolean accepts(Module module, String filter) {
        if (filter.equals("all")) return true;
        if (filter.equals("enabled")) return module.isEnabled();
        try {
            return module.getCategory() == ModuleCategory.valueOf(filter.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static MutableComponent pageButton(String label, String filter, int page) {
        return Component.literal(label).withStyle(style -> style
                .withBold(true)
                .withColor(0xFF70E0A0)
                .withClickEvent(new ClickEvent.RunCommand("@modules " + filter + " " + page)));
    }
}
