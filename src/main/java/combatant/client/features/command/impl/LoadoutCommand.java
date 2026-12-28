/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.player.InventoryPresets;
import net.minecraft.client.resources.language.I18n;

import java.util.function.ObjIntConsumer;

import static combatant.client.features.command.Commands.*;

@CommandInfo(id = "loadout", aliases = {"hotbar"}, descriptionKey = "command.loadout.description")
public final class LoadoutCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        return executes(root, ctx -> invoke(ctx, InventoryPresets::showPreset))
                .then(action("save", InventoryPresets::savePreset))
                .then(action("show", InventoryPresets::showPreset))
                .then(action("apply", InventoryPresets::applyPreset))
                .then(executes(literal("cancel"), ctx -> invoke(ctx, (module, ignored) -> module.cancelPreset())));
    }

    private static LiteralArgumentBuilder<CommandContext> action(String name, ObjIntConsumer<InventoryPresets> handler) {
        return executes(literal(name), ctx -> invoke(ctx, handler))
                .then(executes(argument("preset", CommandArguments.integer(1, 3), CommandSuggestions.of("1", "2", "3")),
                        ctx -> invoke(ctx, handler)));
    }

    private static void invoke(CommandContext ctx, ObjIntConsumer<InventoryPresets> handler) {
        InventoryPresets module = Modules.get(InventoryPresets.class);
        if (module == null) {
            CommandOutput.error(I18n.get("command.loadout.disabled"));
            return;
        }
        handler.accept(module, ctx.integer("preset", module.selectedPreset()));
    }
}
