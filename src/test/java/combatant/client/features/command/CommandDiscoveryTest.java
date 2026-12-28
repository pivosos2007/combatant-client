/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CommandDiscoveryTest {
    @Test
    void discoversAnnotatedProductionCommandsWithoutManualRegistration() {
        List<ClientCommand> commands = CommandManager.getCommands();

        assertTrue(commands.size() >= 18);
        assertNotNull(CommandManager.find("help"));
        assertNotNull(CommandManager.find("friend"));
        assertNotNull(CommandManager.find("coords"));
        assertNull(CommandManager.find("clear"));
        assertNull(CommandManager.find("say"));
        assertNull(CommandManager.find("profiler"));

        HashSet<String> ids = new HashSet<>();
        for (ClientCommand command : commands) {
            CommandMetadata metadata = command.metadata();
            assertTrue(ids.add(metadata.id()), "duplicate command id: " + metadata.id());
            assertNotNull(command.getClass().getAnnotation(CommandInfo.class));
            assertFalse(metadata.descriptionKey().isBlank(), "missing description i18n key: " + metadata.id());
            assertTrue(CommandManager.usage(command).startsWith("@"), "missing generated usage: " + metadata.id());
        }
    }

    @Test
    void loadoutsAreLocalAndDiscoverableByEitherName() {
        ClientCommand command = CommandManager.find("loadout");
        assertNotNull(command);
        assertSame(command, CommandManager.find("hotbar"));
        String usage = CommandManager.usage(command);
        for (String action : List.of("save", "show", "apply", "cancel")) {
            assertTrue(usage.contains(action), usage);
        }
        assertTrue(CommandManager.handle("@loadout apply 4"));
    }

    @Test
    void commandsRequireCommandInfoMetadata() {
        ClientCommand legacy = new LegacyCommand();

        assertThrows(IllegalStateException.class, legacy::metadata);
        assertThrows(IllegalStateException.class, () -> CommandManager.register(legacy));
    }

    @Test
    void generatedUsageAndRejectedRecognizedCommandsUseDeclarations() {
        ClientCommand config = CommandManager.find("config");
        assertNotNull(config);
        String configUsage = CommandManager.usage(config);
        assertTrue(configUsage.contains("save"), configUsage);
        assertTrue(configUsage.contains("load"), configUsage);
        assertTrue(configUsage.contains("path"), configUsage);

        ClientCommand waypoint = CommandManager.find("waypoint");
        assertNotNull(waypoint);
        String waypointUsage = CommandManager.usage(waypoint);
        assertTrue(waypointUsage.contains("add"), waypointUsage);
        assertTrue(waypointUsage.contains("remove"), waypointUsage);
        assertTrue(waypointUsage.contains("list"), waypointUsage);
        assertTrue(waypointUsage.contains("clear"), waypointUsage);

        // A recognized @command with invalid input is consumed locally and never falls through to chat.
        assertTrue(CommandManager.handle("@config definitely_invalid"));
        assertTrue(CommandManager.handle("@toggle"));
    }

    private static final class LegacyCommand implements ClientCommand {
        @Override
        public LiteralArgumentBuilder<CommandContext> declaration(LiteralArgumentBuilder<CommandContext> root) {
            return root;
        }
    }
}
