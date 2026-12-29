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
import combatant.client.config.ConfigLang;
import combatant.client.config.model.Reason;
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
        id = "toggle",
        aliases = "t",
        descriptionKey = "command.toggle.description"
)
public final class ToggleCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        RequiredArgumentBuilder<CommandContext, ToggleState> state =
                argument("state", CommandArguments.toggleState(), CommandSuggestions.of("on", "off", "toggle"));
        RequiredArgumentBuilder<CommandContext, Module> module =
                argument("module", CommandArguments.module(), CommandSuggestions.modules());
        module = executes(module, this::toggle);
        module.then(executes(state, this::toggle));
        root.then(module);
        return root;
    }

    private void toggle(CommandContext ctx) {
        Module module = ctx.argument("module", Module.class);
        ToggleState state = ctx.argument("state", ToggleState.class);
        boolean next = (state == null ? ToggleState.TOGGLE : state).apply(module.isEnabled());
        Reason unavailable = module.availabilityReason();
        if (next && unavailable != null) {
            CommandOutput.error(ModuleText.displayName(module) + " is unavailable: " + ConfigLang.localizeReason(unavailable));
            return;
        }
        module.setEnabled(next);
        if (module.isEnabled() == next) {
            CommandOutput.success(ModuleText.displayName(module) + ": " + (next ? "ON" : "OFF"));
        } else {
            CommandOutput.error("Could not change " + ModuleText.displayName(module) + '.');
        }
    }
}
