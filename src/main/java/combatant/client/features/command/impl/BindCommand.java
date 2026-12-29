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
import combatant.client.input.InputChord;
import combatant.client.input.InputKeyCatalog;

import java.util.List;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "bind",
        aliases = {"binds", "keybind"},
        descriptionKey = "command.bind.description"
)
public final class BindCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("list"), ctx -> listBinds()));
        RequiredArgumentBuilder<CommandContext, InputChord> chord =
                argument("chord", CommandArguments.bindChord(), CommandSuggestions.bindChords());
        RequiredArgumentBuilder<CommandContext, Module> module =
                argument("module", CommandArguments.module(), CommandSuggestions.modules());
        module = executes(module, this::showBind);
        module.then(executes(chord, this::setBind));
        root.then(module);
        return root;
    }

    private void showBind(CommandContext ctx) {
        Module module = ctx.argument("module", Module.class);
        CommandOutput.send(ModuleText.displayName(module) + " bind: " + module.toggleBind().serialized());
    }

    private void setBind(CommandContext ctx) {
        Module module = ctx.argument("module", Module.class);
        InputChord chord = ctx.argument("chord", InputChord.class);
        String serialized = InputKeyCatalog.serializeChord(chord.keys());
        var result = module.toggleBind().set(chord);
        if (result.isRejected()) {
            CommandOutput.error("Could not bind " + ModuleText.displayName(module) + ": " + result.reason());
            return;
        }
        if (result.isApplied()) module.saveConfig();
        CommandOutput.success(ModuleText.displayName(module) + " bound to " + serialized);
    }

    private static void listBinds() {
        List<Module> bound = CommandArguments.sortedModules().stream()
                .filter(module -> !module.toggleBind().isNone())
                .toList();
        if (bound.isEmpty()) {
            CommandOutput.send("No module binds configured.");
            return;
        }
        CommandOutput.send("Module binds: " + bound.size());
        for (Module module : bound) {
            CommandOutput.send(ModuleText.displayName(module) + " - " + module.toggleBind().serialized());
        }
    }
}
