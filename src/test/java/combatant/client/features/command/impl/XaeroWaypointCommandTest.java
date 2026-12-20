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
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class XaeroWaypointCommandTest {
    @Test
    void parsesAbsoluteAndCurrentCoordinates() throws Exception {
        ArgumentType<CommandArguments.XaeroCoordinate> type = CommandArguments.xaeroCoordinate();
        assertEquals(120, type.parse(new StringReader("120")).resolve(7));
        assertEquals(-300, type.parse(new StringReader("-300")).resolve(7));
        assertEquals(7, type.parse(new StringReader("~")).resolve(7));
    }

    @Test
    void rejectsInvalidCoordinates() {
        ArgumentType<CommandArguments.XaeroCoordinate> type = CommandArguments.xaeroCoordinate();
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("  ")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("abc")));
        assertThrows(CommandSyntaxException.class, () -> type.parse(new StringReader("~2")));
    }
}
