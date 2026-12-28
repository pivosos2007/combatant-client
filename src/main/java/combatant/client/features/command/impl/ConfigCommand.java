/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.config.ConfigPaths;
import combatant.client.config.ConfigSerializer;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.module.ModulePersistence;
import net.minecraft.client.resources.language.I18n;

import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "config",
        aliases = {"cfg", "settings"},
        descriptionKey = "command.config.description"
)
public final class ConfigCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        return executes(root, ctx -> save())
                .then(executes(literal("save"), ctx -> save()))
                .then(executes(literal("load"), ctx -> load()))
                .then(executes(literal("reload"), ctx -> load()))
                .then(executes(literal("path"), ctx -> path()))
                .then(executes(literal("folder"), ctx -> path()));
    }

    private void save() {
        ModulePersistence.saveAll();
        ConfigSerializer.saveAll();
        CommandOutput.success(I18n.get("command.config.saved"));
    }

    private void load() {
        ConfigSerializer.loadAll();
        ModulePersistence.loadAll();
        CommandOutput.success(I18n.get("command.config.reloaded"));
    }

    private void path() {
        CommandOutput.send(I18n.get("command.config.directory", ConfigPaths.root().toAbsolutePath()));
    }
}
