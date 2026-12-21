/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Classifies a synchronous client-side interaction using the state of its intended
 * placement cell before and after the call. A local prediction is not a server acknowledgement.
 */
public enum ScaffoldPlacementOutcome {
    /** The interaction was not consumed. */
    REJECTED,
    /** The interaction was consumed without sufficient local placement evidence. */
    CONSUMED,
    /** The intended cell changed to a state associated with the attempted block item. */
    PLACED;

    /**
     * A consumed interaction is not necessarily a placement: the support may have handled it
     * instead. Require a changed canonical block state at the intended cell. Accept either
     * the item's primary block or a block variant registered to the same item (such as a wall
     * variant). Same-block state changes, including stacking slabs, can count as placement.
     * This observation cannot distinguish every possible custom block interaction or later rollback.
     * @param result vanilla interaction result, or null if unavailable
     * @param before state of the intended cell before the interaction
     * @param after state of the same cell after the interaction
     * @param item block item captured before the interaction can consume the stack
     * @return the strongest outcome supported by these local observations
     */
    public static ScaffoldPlacementOutcome observe(InteractionResult result, BlockState before,
                                                   BlockState after, BlockItem item) {
        if (result == null || !result.consumesAction()) return REJECTED;
        if (before == null || after == null || item == null || before == after || after.isAir()) {
            return CONSUMED;
        }
        Block block = after.getBlock();
        return block == item.getBlock() || block.asItem() == item ? PLACED : CONSUMED;
    }
}
