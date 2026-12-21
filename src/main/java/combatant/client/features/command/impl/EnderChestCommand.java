/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.player.EnderChestPlus;

import java.util.Map;

import static combatant.client.features.command.Commands.executes;

@CommandInfo(
        id = "echest",
        aliases = {"enderchest", "ec"},
        descriptionKey = "command.echest.description"
)
public final class EnderChestCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        return executes(root, ctx -> show());
    }

    private void show() {
        EnderChestPlus module = Modules.get(EnderChestPlus.class);
        if (module == null || !module.isEnabled()) {
            CommandOutput.warning("Enable EnderChestPlus first.");
            return;
        }
        if (!module.hasCache()) {
            CommandOutput.warning("Open your ender chest once to cache its contents.");
            return;
        }
        Map<String, Integer> totals = module.totals();
        if (totals.isEmpty()) {
            CommandOutput.send("Ender chest is empty.");
            return;
        }
        CommandOutput.send("Ender chest (" + totals.size() + " kinds):");
        for (Map.Entry<String, Integer> entry : totals.entrySet()) {
            CommandOutput.send(entry.getValue() + "x " + entry.getKey());
        }
    }
}
