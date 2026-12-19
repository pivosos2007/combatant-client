/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import combatant.client.config.model.Reason;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.module.Module;
import net.minecraft.client.resources.language.I18n;

import java.util.List;
import java.util.Locale;

@CommandInfo(
        id = "toggle",
        aliases = "t",
        usage = "@toggle <module> [on|off|toggle]",
        descriptionKey = "command.toggle.description"
)
public final class ToggleCommand implements ClientCommand {
    @Override
    public boolean execute(CommandContext ctx) {
        Module module = CommandUtils.findModule(ctx.arg(0));
        if (module == null) {
            CommandOutput.error(ctx.arg(0) == null ? "Usage: " + metadata().usage() : "Module not found: " + ctx.arg(0));
            return true;
        }
        String stateArg = ctx.arg(1);
        if (!CommandUtils.isState(stateArg)) {
            CommandOutput.warning("Usage: " + metadata().usage());
            return true;
        }
        boolean next = CommandUtils.parseState(stateArg, module.isEnabled());
        Reason unavailable = module.availabilityReason();
        if (next && unavailable != null) {
            CommandOutput.error(module.getDisplayName() + " is unavailable: " + localize(unavailable));
            return true;
        }
        module.setEnabled(next);
        if (module.isEnabled() == next) {
            CommandOutput.success(module.getDisplayName() + ": " + (next ? "ON" : "OFF"));
        } else {
            CommandOutput.error("Could not change " + module.getDisplayName() + '.');
        }
        return true;
    }

    @Override
    public List<String> suggest(CommandContext ctx, int argIndex, String token) {
        if (argIndex == 1) return CommandUtils.suggestModules(token);
        if (argIndex == 2) {
            String lower = token == null ? "" : token.toLowerCase(Locale.ROOT);
            return List.of("on", "off", "toggle").stream().filter(value -> value.startsWith(lower)).toList();
        }
        return List.of();
    }

    private static String localize(Reason reason) {
        String code = reason.code();
        try {
            String formatted = reason.args().isEmpty()
                    ? I18n.get(code)
                    : I18n.get(code, reason.args().toArray());
            if (formatted != null && !formatted.isBlank()
                    && !formatted.equals(code) && !formatted.startsWith("Format error:")) {
                return formatted.trim();
            }
        } catch (RuntimeException ignored) {
            // Headless tests may not initialize Minecraft localization.
        }
        return code;
    }
}
