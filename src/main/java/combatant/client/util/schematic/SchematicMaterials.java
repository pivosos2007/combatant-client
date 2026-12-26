/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.List;

/**
 * Estimates the placement items required by a schematic palette histogram.
 * Counts represent individual items rather than occupied cells; derived states and secondary halves
 * of multi-block structures may contribute no items. The estimate does not simulate placement or
 * inspect the world.
 */
public final class SchematicMaterials {

    /** Properties that count the items stacked into one cell. */
    private static final IntegerProperty[] PIECE_COUNTS = {
            BlockStateProperties.CANDLES,
            BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS,
            BlockStateProperties.LAYERS,
            BlockStateProperties.FLOWER_AMOUNT,
            BlockStateProperties.SEGMENT_AMOUNT
    };
    private static final BooleanProperty[] FACES = {
            BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH,
            BlockStateProperties.WEST, BlockStateProperties.UP, BlockStateProperties.DOWN
    };

    private SchematicMaterials() {
    }

    /**
     * An aggregated material requirement.
     *
     * @param item the item used for placement
     * @param count the number of items required
     */
    public record Entry(Item item, int count) {
    }

    /**
     * The item that places this state, or air for cells nobody places by hand: piston heads, moving pistons,
     * fluids and bubble columns. Wall torches, dust, string and filled cauldrons resolve through the block's own
     * item (torch, redstone, string) or the empty cauldron.
     *
     * @param state the palette state, or null
     * @return the placement item, or {@link Items#AIR} if none is counted
     */
    public static Item itemFor(BlockState state) {
        if (state == null || state.isAir() || StateComparison.derived(state)) return Items.AIR;
        if (state.getBlock() instanceof AbstractCauldronBlock) return Items.CAULDRON;
        return state.getBlock().asItem();
    }

    /**
     * How many items one cell of this state costs: the second half of doors, beds and tall plants is free,
     * double slabs cost two, and stacked blocks (candles, sea pickles, turtle eggs, snow layers, petals, lichen
     * faces) cost one per piece.
     *
     * @param state the palette state, or null
     * @return the estimated number of placement items, zero when none is required
     */
    public static int itemsPerCell(BlockState state) {
        return itemFor(state) == Items.AIR ? 0 : placeableItemsPerCell(state);
    }

    /** Counts pieces of a state whose placement item has already been resolved as non-air. */
    private static int placeableItemsPerCell(BlockState state) {
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return 0;
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) return 0;
        if (state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) return 2;
        for (IntegerProperty pieces : PIECE_COUNTS) {
            if (state.hasProperty(pieces)) return state.getValue(pieces);
        }
        if (state.getBlock() instanceof MultifaceBlock) return Math.max(1, faceCount(state));
        return 1;
    }

    private static int faceCount(BlockState state) {
        int faces = 0;
        for (BooleanProperty face : FACES) {
            if (state.hasProperty(face) && state.getValue(face)) faces++;
        }
        return faces;
    }

    /**
     * Aggregates non-air palette entries by item identity. The histogram must use the schematic's
     * palette indices and nonnegative cell counts; index zero is reserved for air and ignored.
     * Counts use int arithmetic. The input histogram is not modified or retained.
     *
     * @param schematic the source of palette states
     * @param paletteHistogram cell counts by palette index
     * @return a new mutable list sorted by descending item count, then by item string representation
     */
    public static List<Entry> materials(Schematic schematic, int[] paletteHistogram) {
        Reference2IntOpenHashMap<Item> totals = new Reference2IntOpenHashMap<>();
        for (int i = 1; i < paletteHistogram.length; i++) {
            int cells = paletteHistogram[i];
            if (cells == 0) continue;
            BlockState state = schematic.paletteState(i);
            Item item = itemFor(state);
            if (item == Items.AIR) continue;
            int perCell = placeableItemsPerCell(state);
            if (perCell == 0) continue;
            totals.addTo(item, cells * perCell);
        }
        List<Entry> out = new ArrayList<>(totals.size());
        var entries = totals.reference2IntEntrySet().fastIterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            out.add(new Entry(entry.getKey(), entry.getIntValue()));
        }
        out.sort((a, b) -> b.count != a.count ? Integer.compare(b.count, a.count)
                : a.item.toString().compareTo(b.item.toString()));
        return out;
    }

    /**
     * Counts matching item instances in the player's main inventory and offhand, excluding armor.
     * Stack components are not part of the match.
     *
     * @param player the inventory owner, or null
     * @param item the item identity to count, or null
     * @return the number of matching items, zero for absent player or item, or air
     */
    public static int countInInventory(Player player, Item item) {
        if (player == null || item == null || item == Items.AIR) return 0;
        Inventory inventory = player.getInventory();
        int count = 0;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && stack.getItem() == item) count += stack.getCount();
        }
        ItemStack offhand = inventory.getItem(Inventory.SLOT_OFFHAND);
        if (!offhand.isEmpty() && offhand.getItem() == item) count += offhand.getCount();
        return count;
    }
}
