/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class WorldPassCompilerTest {
    @Test
    void retainsDrawOrderInBothPassesWithOneAdmissionCheckPerCommand() {
        List<WorldDrawCommand> commands = new WorldCommandBuffer().commands();
        List<WorldDrawCommand> expectedSelected = new ArrayList<>();
        List<WorldDrawCommand> expectedDeferred = new ArrayList<>();
        for (int i = 0; i < 1024; i++) {
            WorldDrawCommand command = new WorldDrawCommand(null, null, i, null, null);
            commands.add(command);
            (i % 2 == 0 ? expectedSelected : expectedDeferred).add(command);
        }

        AtomicInteger checked = new AtomicInteger();
        List<WorldDrawCommand> deferred = WorldPassCompiler.deferUnselected(commands, command -> {
            assertEquals(checked.getAndIncrement(), command.lineWidthBits());
            return command.lineWidthBits() % 2 == 0;
        });

        assertEquals(1024, checked.get());
        assertEquals(expectedSelected, commands);
        assertEquals(expectedDeferred, deferred);
    }
}
