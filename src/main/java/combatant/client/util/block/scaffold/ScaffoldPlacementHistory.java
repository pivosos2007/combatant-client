/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.function.Function;

/**
 * Bounded, client-thread history of locally observed placements. The caller owns the
 * player/level scope and clears this history when either changes. A retained observation
 * can invalidate learned geometry but cannot establish server acceptance.
 */
public final class ScaffoldPlacementHistory {
    /** Maximum number of distinct recently placed cells retained for reconciliation. */
    static final int CAPACITY = 16;

    private final LinkedHashMap<BlockPos, Observation> recent = new LinkedHashMap<>(CAPACITY + 1);

    /**
     * Records the before/after states of a locally observed placement. Repeated placement at
     * the same cell replaces its observation and moves it to the newest end of the history.
     * The position is copied if mutable. The states are canonical immutable block states.
     * @param pos intended placement cell
     * @param before state immediately before the interaction
     * @param after locally observed placed state, already classified as a placement
     * @throws NullPointerException if any argument is null
     */
    public void record(BlockPos pos, BlockState before, BlockState after) {
        BlockPos key = Objects.requireNonNull(pos, "pos").immutable();
        Observation observation = new Observation(Objects.requireNonNull(before, "before"),
                Objects.requireNonNull(after, "after"));
        recent.remove(key);
        recent.put(key, observation);
        if (recent.size() > CAPACITY) recent.pollFirstEntry();
    }

    /**
     * Finds the oldest retained observation that is no longer consistent with the world.
     * A missing state, different block identity or return to the exact pre-placement state
     * invalidates the observation. Other state changes on the same block are tolerated,
     * including neighbor-driven changes. Neither the history nor the world is modified.
     * @param readState state lookup in the same level as the observations
     * @return the invalid cell, or null if none of the retained observations contradicts the world
     */
    public BlockPos firstInvalid(Function<BlockPos, BlockState> readState) {
        for (var entry : recent.entrySet()) {
            Observation observation = entry.getValue();
            BlockState current = readState.apply(entry.getKey());
            if (current == null || current == observation.before()
                    || current.getBlock() != observation.after().getBlock()) {
                return entry.getKey();
            }
        }
        return null;
    }

    /** Discards all observations without changing the world or placement cadence. */
    public void clear() {
        recent.clear();
    }

    private record Observation(BlockState before, BlockState after) { }
}
