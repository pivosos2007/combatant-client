/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Keeps the documented command table in sync with the production command catalog. */
class ClientCommandsDocSyncTest {
    private static final Pattern DOC_COMMAND = Pattern.compile("^\\|\\s*`@([a-z0-9_-]+)`\\s*\\|(.*)$");
    private static final Pattern DOC_ALIAS = Pattern.compile("`@([a-z0-9_-]+)`");

    @Test
    void documentedCommandsAndAliasesMatchProductionCatalog() throws IOException {
        Map<String, Set<String>> documented = readDocumentedCatalog(Path.of("CLIENT_COMMANDS.md"));

        Map<String, Set<String>> production = new LinkedHashMap<>();
        for (ClientCommand command : CommandManager.getCommands()) {
            CommandMetadata metadata = command.metadata();
            assertNull(production.put(metadata.id(), Set.copyOf(metadata.aliases())),
                    "duplicate production command id: " + metadata.id());
        }

        assertEquals(production.keySet(), documented.keySet(),
                "CLIENT_COMMANDS.md must list exactly the production commands");
        for (Map.Entry<String, Set<String>> entry : production.entrySet()) {
            assertEquals(entry.getValue(), documented.get(entry.getKey()),
                    "CLIENT_COMMANDS.md aliases differ for @" + entry.getKey());
        }
    }

    private static Map<String, Set<String>> readDocumentedCatalog(Path document) throws IOException {
        Map<String, Set<String>> rows = new LinkedHashMap<>();
        for (String line : Files.readAllLines(document, StandardCharsets.UTF_8)) {
            Matcher row = DOC_COMMAND.matcher(line);
            if (!row.matches()) continue;
            String id = row.group(1);
            String aliasCell = splitAliasCell(row.group(2));
            Set<String> aliases = new LinkedHashSet<>();
            Matcher alias = DOC_ALIAS.matcher(aliasCell);
            while (alias.find()) aliases.add(alias.group(1));
            assertNull(rows.put(id, Set.copyOf(aliases)), "duplicate documentation row: @" + id);
        }
        assertFalse(rows.isEmpty(), "no command rows found in CLIENT_COMMANDS.md");
        return rows;
    }

    /** The alias cell ends at the next unescaped pipe, mirroring the markdown table layout. */
    private static String splitAliasCell(String remainder) {
        StringBuilder cell = new StringBuilder();
        for (int i = 0; i < remainder.length(); i++) {
            char c = remainder.charAt(i);
            if (c == '|' && (i == 0 || remainder.charAt(i - 1) != '\\')) break;
            cell.append(c);
        }
        return cell.toString();
    }
}
