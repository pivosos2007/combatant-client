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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SchematicAttentionTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aggregatesEqualStateReferencesAcrossPaletteSlots() {
        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState lava = Blocks.LAVA.defaultBlockState();
        BlockState[] palette = {Blocks.AIR.defaultBlockState(), water, water, lava, Blocks.STONE.defaultBlockState()};
        Schematic schematic = new Schematic("t", "t", "", "", 8, 1, 1, palette,
                new String[]{"air", "water1", "water2", "lava", "stone"},
                new short[]{1, 1, 2, 2, 2, 3, 4, 4}, 8, 1, List.of());
        List<SchematicAttention.Entry> issues = SchematicAttention.staticIssues(schematic, new int[]{0, 2, 3, 1, 2});
        assertEquals(List.of(
                new SchematicAttention.Entry(null, water, SchematicAttention.Reason.FLUID, 5),
                new SchematicAttention.Entry(null, lava, SchematicAttention.Reason.FLUID, 1)), issues);
    }
}
