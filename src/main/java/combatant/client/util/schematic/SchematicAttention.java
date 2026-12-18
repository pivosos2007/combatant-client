/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Describes schematic states that require attention during construction. Static entries aggregate
 * cells by block-state identity without inspecting the world. Positional entries may represent
 * individual failures or approximations reported by the builder.
 */
public final class SchematicAttention {

    public enum Reason {
        /** A fluid or bubble column: needs a bucket, the builder leaves the cell. */
        FLUID,
        /** Waterlogged in the schematic: comes out dry unless the cell already holds water. */
        WATERLOGGED,
        /** Opened by hand in the schematic, but only power opens it (iron door or trapdoor). */
        NOT_BY_HAND,
        /** No reachable click produces the state (a piston that must face down from below); placed approximately. */
        APPROXIMATE,
        /** Placed in another state that clicking does not fix. */
        WRONG_STATE,
        /** Placing it now would fire, move or light it; waited, then placed anyway. */
        WOULD_TRIGGER,
        /** TNT that would be powered the moment it lands: not placed. */
        TNT_POWERED,
        /** Clicks on the placed block did not reach the wanted delay, mode, note or position. */
        ADJUST_FAILED,
        /** Still missing when the builder gave up waiting and placed power anyway. */
        BEFORE_POWER
    }

    /** {@code pos} is null for a static entry; {@code count} is the number of cells it stands for. */
    public record Entry(BlockPos pos, BlockState state, Reason reason, int count) {
    }

    private SchematicAttention() {
    }

    /**
     * Aggregates static construction issues by block-state identity. Multiple palette slots
     * referencing the same state contribute to a single count. Slot zero is reserved for air;
     * slots beyond either input's length are ignored. The histogram must contain non-negative
     * counts from the supplied schematic.
     *
     * @param schematic source of palette states
     * @param paletteHistogram cell counts indexed by palette slot
     * @return a mutable list of issues in descending count order; ties have no specified order
     */
    public static List<Entry> staticIssues(Schematic schematic, int[] paletteHistogram) {
        Reference2IntOpenHashMap<BlockState> totals = new Reference2IntOpenHashMap<>();
        int limit = Math.min(paletteHistogram.length, schematic.paletteSize());
        for (int i = 1; i < limit; i++) {
            int count = paletteHistogram[i];
            if (count == 0) continue;
            BlockState state = schematic.paletteState(i);
            if (staticReason(state) != null) totals.addTo(state, count);
        }
        List<Entry> list = new ArrayList<>(totals.size());
        var entries = totals.reference2IntEntrySet().fastIterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            BlockState state = entry.getKey();
            list.add(new Entry(null, state, staticReason(state), entry.getIntValue()));
        }
        list.sort((a, b) -> Integer.compare(b.count(), a.count()));
        return list;
    }

    /**
     * Classifies a state using only its block and properties, not the current world.
     *
     * @param state non-null schematic state
     * @return the static issue, or {@code null} if none is recognized
     */
    static Reason staticReason(BlockState state) {
        if (StateComparison.derived(state)) {
            return state.getFluidState().isEmpty() ? null : Reason.FLUID;
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            return Reason.WATERLOGGED;
        }
        if (state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN)
                && !StateComparison.ignored(state, BlockStateProperties.OPEN)
                && StateAdjustments.adjustableProperty(state) == null) {
            return Reason.NOT_BY_HAND;
        }
        return null;
    }
}
