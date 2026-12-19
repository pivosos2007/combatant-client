/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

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
        }
    }

    @Test
    void commandsRequireCommandInfoMetadata() {
        ClientCommand legacy = new LegacyCommand();

        assertThrows(IllegalStateException.class, legacy::metadata);
        assertThrows(IllegalStateException.class, () -> CommandManager.register(legacy));
    }

    private static final class LegacyCommand implements ClientCommand {
        @Override
        public boolean execute(CommandContext ctx) {
            return true;
        }
    }
}
