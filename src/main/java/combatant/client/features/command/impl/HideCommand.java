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
import combatant.client.features.command.ToggleState;
import combatant.client.features.module.Module;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;

@CommandInfo(
        id = "hide",
        aliases = {"modulevisibility", "showmodule"},
        descriptionKey = "command.hide.description"
)
public final class HideCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        RequiredArgumentBuilder<CommandContext, ToggleState> state =
                argument("state", CommandArguments.toggleState(), CommandSuggestions.of("on", "off", "toggle"));
        RequiredArgumentBuilder<CommandContext, Module> module =
                argument("module", CommandArguments.module(), CommandSuggestions.modules());
        module = executes(module, this::hide);
        module.then(executes(state, this::hide));
        root.then(module);
        return root;
    }

    private void hide(CommandContext ctx) {
        Module module = ctx.argument("module", Module.class);
        ToggleState state = ctx.argument("state", ToggleState.class);
        boolean hidden = (state == null ? ToggleState.TOGGLE : state).apply(!module.isShownInModuleList());
        module.setShownInModuleList(!hidden);
        CommandOutput.success(ModuleText.displayName(module) + (hidden ? " hidden from ModuleList" : " shown in ModuleList"));
    }
}
