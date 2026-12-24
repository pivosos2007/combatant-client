/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.impl.ProfilerCommand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keeps the documented comparable capture scenarios parseable by the development profiler command. */
class CombatantCaptureScenarioTest {
    private static CommandNode<CommandContext> declaration() {
        LiteralArgumentBuilder<CommandContext> root = LiteralArgumentBuilder.literal("profiler");
        return new ProfilerCommand().declaration(root).build();
    }

    private static void assertParses(CommandNode<CommandContext> root, String command) throws Exception {
        CommandNode<CommandContext> node = root;
        for (String token : command.split("\\s+")) {
            CommandNode<CommandContext> next = null;
            for (CommandNode<CommandContext> child : node.getChildren()) {
                if (child instanceof LiteralCommandNode<CommandContext> literal
                        && literal.getLiteral().equalsIgnoreCase(token)) {
                    next = literal;
                    break;
                }
            }
            if (next == null) {
                for (CommandNode<CommandContext> child : node.getChildren()) {
                    if (!(child instanceof ArgumentCommandNode<CommandContext, ?> argument)) continue;
                    StringReader reader = new StringReader(token);
                    argument.getType().parse(reader);
                    assertTrue(!reader.canRead(), command + " token=" + token);
                    next = child;
                    break;
                }
            }
            assertNotNull(next, command + " token=" + token);
            node = next;
        }
        assertNotNull(node.getCommand(), command);
    }

    @Test
    void documentedScenarioCommandsReachExecutableLeaves() throws Exception {
        CommandNode<CommandContext> root = declaration();
        String[] commands = {
                "overview 30",
                "trace combatant.client - 16 200000 20 600 all 64",
                "trace combatant.client.render.engine - 16 200000 20 600 off",
                "trace combatant.client.render.engine.framegraph - 16 200000 20 600 off",
                "trace combatant.client.render.engine.renderer.ui.runtime - 16 200000 20 600 off",
                "draws 600 20 200000",
                "js 600 20 64 gpu",
                "arm combatant.client 16 10 5 120 gpu 200000 8 64 0",
                "status",
                "trigger",
                "stop"
        };
        for (String command : commands) assertParses(root, command);
    }

    @Test
    void documentedTriggerAndThreadOptionsParse() throws Exception {
        CommandNode<CommandContext> root = declaration();
        String[] commands = {
                "arm combatant.client 16 10 5 120 js 200000 8 32 5 name:Render%20thread",
                "trace combatant.client - 16 200000 20 600 all 64 name:Render%20thread",
                "draws 600 20 200000 all",
                "js 600 20 64 off all",
                "status"
        };
        for (String command : commands) assertParses(root, command);
    }
}
