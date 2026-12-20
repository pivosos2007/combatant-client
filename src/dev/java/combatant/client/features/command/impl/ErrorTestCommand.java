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
import combatant.client.features.gui.diagnostics.FailureText;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.modules.misc.DevErrorProbe;
import combatant.client.runtime.CombatantBuild;

import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

/** Explicit development harness. No production class or command depends on this source set. */
@CommandInfo(id = "errortest", descriptionKey = "command.errortest.description")
public final class ErrorTestCommand implements ClientCommand {
    @Override
    public boolean isAvailable() {
        return CombatantBuild.isDevelopmentBuild();
    }

    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("status"), ctx -> withProbe(DevErrorProbe::status)));
        root.then(executes(literal("reset"), ctx -> withProbe(DevErrorProbe::resetFixture)));
        root.then(executes(literal("tick"), ctx -> withProbe(DevErrorProbe::armTick)));
        for (String action : java.util.List.of("event", "setting", "component", "enable", "recovery")) {
            root.then(executes(literal(action), ctx -> withProbe(probe -> probe.runScenario(action))));
        }
        root.then(executes(literal("cleanup"), ctx -> withProbe(probe -> probe.armScenario("Cleanup"))));
        return executes(root, this::defaultAction);
    }

    private void defaultAction(CommandContext ctx) {
        withProbe(probe -> {
            if (!probe.isEnabled()) probe.setEnabled(true);
            probe.runScenario("event");
        });
    }

    private static void withProbe(java.util.function.Consumer<DevErrorProbe> action) {
        DevErrorProbe probe = ModuleManager.get(DevErrorProbe.class);
        if (probe == null) {
            CommandOutput.warning(FailureText.tr("dev.not_registered"));
            return;
        }
        action.accept(probe);
    }
}
