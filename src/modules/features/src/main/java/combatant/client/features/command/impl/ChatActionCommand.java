/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import combatant.client.features.command.ClientCommand;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandInfo;
import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.chat.actions.ChatMessageActions;
import combatant.client.features.gui.chat.actions.MessageActionRegistry;
import combatant.client.features.gui.diagnostics.FailureText;

import static combatant.client.features.command.Commands.argument;
import static combatant.client.features.command.Commands.executes;

/** Local-only transport for inline message actions, including vanilla chat fallback. */
@CommandInfo(id = "chataction", descriptionKey = "command.chataction.description")
public final class ChatActionCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        RequiredArgumentBuilder<CommandContext, String> action = executes(
                argument("action", CommandArguments.string()), this::invoke);
        RequiredArgumentBuilder<CommandContext, String> token = argument("token", CommandArguments.string());
        token.then(action);
        return root.then(token);
    }

    private void invoke(CommandContext ctx) {
        MessageActionRegistry.Result result = ChatMessageActions.invoke(ctx.string("token"), ctx.string("action"));
        if (result != MessageActionRegistry.Result.EXECUTED) {
            CommandOutput.warning(FailureText.tr("action.unavailable"));
        }
    }
}
