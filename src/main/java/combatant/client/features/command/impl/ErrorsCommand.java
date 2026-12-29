/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.command.impl;

import combatant.client.features.module.ModuleText;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.command.CommandSuggestions;
import combatant.client.features.gui.chat.diagnostics.FailureDiagnostics;
import combatant.client.features.gui.diagnostics.FailureText;
import combatant.client.features.module.Module;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureRegistry.Failure;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(id = "errors", descriptionKey = "command.errors.description")
public final class ErrorsCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("list"), ctx -> history()));
        LiteralArgumentBuilder<CommandContext> show = literal("show");
        show.then(executes(argument("id", CommandArguments.longValue()),
                ctx -> FailureDiagnostics.show(ErrorHandler.byId(ctx.longValue("id")))));
        root.then(show);
        LiteralArgumentBuilder<CommandContext> retry = literal("retry");
        retry.then(executes(argument("module", CommandArguments.module(), CommandSuggestions.modules()), this::retry));
        root.then(retry);
        return executes(root, ctx -> history());
    }

    private void retry(CommandContext ctx) {
        Module module = ctx.argument("module", Module.class);
        if (module == null || ErrorHandler.failure(module) == null) {
            CommandOutput.warning(FailureText.tr("command.no_module"));
            return;
        }
        boolean recovered = FailureIsolation.retryModule(module);
        if (!recovered) CommandOutput.warning(FailureText.tr("recovery.still_unavailable", ModuleText.displayName(module)));
        else CommandOutput.success(FailureText.tr("recovery.success", ModuleText.displayName(module)));
    }

    private static void history() {
        List<Failure> history = ErrorHandler.history();
        if (history.isEmpty()) {
            CommandOutput.send(FailureText.tr("command.empty"));
            return;
        }
        MutableComponent out = Component.literal(FailureText.tr("command.recent"));
        for (Failure failure : history.reversed().stream().limit(12).toList()) {
            out.append(Component.literal("\n" + FailureText.tr("command.entry", failure.id(), failure.component(), FailureText.state(failure.state()))));
            out.append(Component.literal("[" + FailureText.tr("action.show_short") + "]").withStyle(style -> style.withColor(0xFFFF7777)
                    .withUnderlined(true)
                    .withClickEvent(new ClickEvent.RunCommand("@errors show " + failure.id()))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal(FailureText.tr("action.show"))))));
        }
        CommandOutput.send(out);
    }
}
