/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.addon.AddonIssue;
import combatant.client.addon.AddonManager;
import combatant.client.addon.AddonSnapshot;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;

import java.util.List;
import java.util.Locale;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "addons",
        descriptionKey = "command.addons.description"
)
public final class AddonsCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        CommandSuggestions addonIds = (ctx, token) -> CommandSuggestions.matching(token,
                AddonManager.snapshots().stream().map(AddonSnapshot::id).toList());
        root.then(executes(literal("list"), ctx -> list()));
        root.then(executes(literal("scan"), ctx -> scan()));
        LiteralArgumentBuilder<CommandContext> enable = literal("enable");
        enable.then(executes(argument("id", CommandArguments.string(), addonIds), ctx -> setEnabled(ctx, true)));
        root.then(enable);
        LiteralArgumentBuilder<CommandContext> disable = literal("disable");
        disable.then(executes(argument("id", CommandArguments.string(), addonIds), ctx -> setEnabled(ctx, false)));
        root.then(disable);
        return executes(root, ctx -> list());
    }

    private static void setEnabled(CommandContext ctx, boolean enabled) {
        String id = ctx.string("id");
        boolean ok = AddonManager.setEnabled(id, enabled);
        CommandOutput.send(ok
                ? "Addon " + id + " " + (enabled ? "enabled" : "disabled")
                : "Addon not found: " + id);
    }

    private static void list() {
        List<AddonSnapshot> addons = AddonManager.snapshots();
        if (addons.isEmpty()) {
            CommandOutput.send("No Combatant addons installed.");
            return;
        }
        for (AddonSnapshot addon : addons) {
            CommandOutput.send(addon.id() + " " + addon.version()
                    + " [" + addon.status().name().toLowerCase(Locale.ROOT) + "]"
                    + " modules=" + addon.modules()
                    + " hud=" + (addon.draggableHudElements() + addon.staticHudElements())
                    + " commands=" + addon.commands()
                    + " clickGui=" + addon.clickGuiSections()
                    + " extensions=" + addon.moduleExtensions()
                    + " irisPatches=" + addon.irisPatchManifests()
                    + (addon.restartRequired() ? " restart-required" : ""));
        }
    }

    private static void scan() {
        for (AddonIssue issue : AddonManager.scan()) {
            CommandOutput.send("Addon scan " + issue.severity().name().toLowerCase(Locale.ROOT)
                    + " [" + issue.addonId() + "]: " + issue.message()
                    + (issue.detail() == null || issue.detail().isBlank() ? "" : " (" + issue.detail() + ")"));
        }
    }
}
