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
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeState;

import java.nio.file.Path;

import static combatant.client.features.command.Commands.executes;
import static combatant.client.features.command.Commands.literal;

@CommandInfo(
        id = "runtime",
        aliases = {"panic", "jarreplace"},
        descriptionKey = "command.runtime.description"
)
public final class RuntimeCommand implements ClientCommand {
    @Override
    public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
        root.then(executes(literal("status"), ctx -> sendStatus()));
        root.then(executes(literal("panic"), ctx -> panic()));
        root.then(executes(literal("resume"), ctx -> resume()));
        root.then(executes(literal("jar"), ctx -> prepareJarReplacement()));
        root.then(executes(literal("replace"), ctx -> prepareJarReplacement()));
        root.then(executes(literal("source"), ctx -> source()));
        return executes(root, ctx -> sendStatus());
    }

    private static void panic() {
        ClientRuntime.toggleSoftPanic("runtime command");
        CommandOutput.send("Runtime state: " + ClientRuntime.state());
    }

    private static void resume() {
        if (ClientRuntime.state() == ClientRuntimeState.SOFT_PANIC) {
            ClientRuntime.resumeSoftPanic("runtime command");
        }
        CommandOutput.send("Runtime state: " + ClientRuntime.state());
    }

    private static void prepareJarReplacement() {
        ClientRuntime.prepareJarReplacement("runtime command");
        CommandOutput.send("Client is fully disabled for safe JAR replacement. Restart Minecraft to use the new JAR.");
    }

    private static void source() {
        Path jar = ClientRuntime.loaderBridge().currentModJarPath();
        CommandOutput.send("Loader: standardFabric=" + ClientRuntime.loaderBridge().isStandardFabric()
                + ", safeJarReplacement=" + ClientRuntime.loaderBridge().supportsSafeJarReplacement());
        CommandOutput.send("Current mod source: " + (jar == null ? "<unknown>" : jar.toAbsolutePath()));
        CommandOutput.send("Combatant class source: "
                + ClientRuntime.loaderBridge().describeClassSource("combatant.client.Combatant"));
    }

    private static void sendStatus() {
        for (String line : ClientRuntime.diagnostics().lines()) {
            CommandOutput.send(line);
        }
    }
}
