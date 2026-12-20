/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import combatant.client.features.command.CommandArguments;
import combatant.client.features.command.CommandContext;
import combatant.client.features.command.CommandSuggestions;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CommandHelpersTest {

    @Test
    void waypointCoordinateArgumentAcceptsFiniteAndRelativeAndRejectsNonFinite() throws Exception {
        ArgumentType<CommandArguments.WaypointCoordinate> type = CommandArguments.waypointCoordinate();
        assertEquals(42.5, type.parse(new StringReader("42.5")).resolve(10.0));
        assertEquals(10.0, type.parse(new StringReader("~")).resolve(10.0));
        assertEquals(-0.5, type.parse(new StringReader("~-10.5")).resolve(10.0));

        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("NaN")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("Infinity")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("-Infinity")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("~NaN")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("~Infinity")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("  ")));
    }

    @Test
    void bindChordSuggestionsFilterKeysAndChordsByPrefix() {
        CommandSuggestions suggestions = CommandSuggestions.bindChords();
        CommandContext ctx = new CommandContext(null, "@bind killaura ", "bind", List.of("killaura", ""));

        List<String> defaults = suggestions.suggest(ctx, "");
        assertEquals(List.of("NONE", "R", "V", "LEFT_CTRL+R"), defaults);

        List<String> leftMatches = suggestions.suggest(ctx, "LEF");
        assertTrue(leftMatches.contains("LEFT_CTRL"));
        assertTrue(leftMatches.contains("LEFT_SHIFT"));
        assertFalse(leftMatches.contains("R"));
        assertFalse(leftMatches.contains("NONE"));

        List<String> chordMatches = suggestions.suggest(ctx, "LEFT_CTRL+R");
        assertTrue(chordMatches.contains("LEFT_CTRL+R"));
        assertTrue(chordMatches.contains("LEFT_CTRL+RIGHT"));
        assertFalse(chordMatches.contains("LEFT_CTRL+NONE"));
    }
}
