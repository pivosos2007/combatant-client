/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command.impl;

import combatant.client.features.command.CommandContext;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CommandHelpersTest {

    @Test
    void waypointParseCoordinateAcceptsFiniteAndRelativeAndRejectsNonFinite() {
        assertEquals(42.5, WaypointCommand.parseCoordinate("42.5", 10.0));
        assertEquals(10.0, WaypointCommand.parseCoordinate("~", 10.0));
        assertEquals(-0.5, WaypointCommand.parseCoordinate("~-10.5", 10.0));

        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("NaN", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("Infinity", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("-Infinity", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("~NaN", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("~Infinity", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate("  ", 10.0));
        assertThrows(NumberFormatException.class, () -> WaypointCommand.parseCoordinate(null, 10.0));
    }

    @Test
    void bindCommandSuggestFiltersKeysAndChordsByPrefix() {
        BindCommand cmd = new BindCommand();
        CommandContext ctx = new CommandContext(null, "@bind killaura ", "bind", List.of("killaura", ""));

        List<String> defaults = cmd.suggest(ctx, 2, "");
        assertEquals(List.of("NONE", "R", "V", "LEFT_CTRL+R"), defaults);

        List<String> leftMatches = cmd.suggest(ctx, 2, "LEF");
        assertTrue(leftMatches.contains("LEFT_CTRL"));
        assertTrue(leftMatches.contains("LEFT_SHIFT"));
        assertFalse(leftMatches.contains("R"));
        assertFalse(leftMatches.contains("NONE"));

        List<String> chordMatches = cmd.suggest(ctx, 2, "LEFT_CTRL+R");
        assertTrue(chordMatches.contains("LEFT_CTRL+R"));
        assertTrue(chordMatches.contains("LEFT_CTRL+RIGHT"));
        assertFalse(chordMatches.contains("LEFT_CTRL+NONE"));
    }
}
