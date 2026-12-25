/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchematicTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Warnings must remain stable when their producer or a consumer attempts to mutate them. */
    @Test
    void warningsAreAnImmutableSnapshot() {
        List<String> warnings = new ArrayList<>(List.of("unknown block"));
        Schematic schematic = new Schematic("test", "test", "", "", 1, 1, 1,
                new BlockState[]{Blocks.AIR.defaultBlockState()}, new String[]{"minecraft:air"},
                new short[1], 0, 1, warnings);
        warnings.clear();
        assertEquals(List.of("unknown block"), schematic.warnings());
        assertThrows(UnsupportedOperationException.class, () -> schematic.warnings().clear());
    }
}
