/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureNbtReaderTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** The mathematical volume is 2^64, but a long multiplication wraps to zero. */
    @Test
    void rejectsOverflowingVolumeBeforeReadingPalette() {
        CompoundTag root = root(1 << 30, 1 << 30, 16);
        IOException failure = assertThrows(IOException.class,
                () -> StructureNbtReader.parse(root, "oversize", LitematicReader::resolveState));
        assertTrue(failure.getMessage().startsWith("Schematic too large:"));
    }

    /** Repeated non-air entries overwrite the cell without increasing occupancy. */
    @Test
    void countsDistinctOccupiedCells() throws IOException {
        CompoundTag root = root(2, 1, 1);
        ListTag blocks = new ListTag();
        blocks.add(block(0, 0));
        blocks.add(block(0, 1));
        blocks.add(block(1, 0));
        root.put("blocks", blocks);

        Schematic schematic = StructureNbtReader.parse(root, "duplicates", LitematicReader::resolveState);
        assertEquals(2, schematic.totalBlocks());
        assertSame(Blocks.DIRT, schematic.state(0, 0, 0).getBlock());
        assertSame(Blocks.STONE, schematic.state(1, 0, 0).getBlock());
        assertEquals(schematic.totalBlocks(), LayerStats.compute(schematic).blocksInLayer(0));
    }

    private static CompoundTag root(int x, int y, int z) {
        CompoundTag root = new CompoundTag();
        root.put("size", coordinates(x, y, z));
        ListTag palette = new ListTag();
        for (String name : new String[]{"minecraft:stone", "minecraft:dirt"}) {
            CompoundTag state = new CompoundTag();
            state.putString("Name", name);
            palette.add(state);
        }
        root.put("palette", palette);
        return root;
    }

    private static CompoundTag block(int x, int state) {
        CompoundTag block = new CompoundTag();
        block.put("pos", coordinates(x, 0, 0));
        block.putInt("state", state);
        return block;
    }

    private static ListTag coordinates(int x, int y, int z) {
        ListTag list = new ListTag();
        list.add(IntTag.valueOf(x));
        list.add(IntTag.valueOf(y));
        list.add(IntTag.valueOf(z));
        return list;
    }
}
