/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.events.impl;

import combatant.client.events.Event;
import net.minecraft.core.BlockPos;

/** Local block placement succeeded on the client. Server reconciliation may still follow. */
public final class BlockPlacedEvent extends Event {
    private final BlockPos pos;

    public BlockPlacedEvent(BlockPos pos) {
        this.pos = pos.immutable();
    }

    public BlockPos getPos() {
        return pos;
    }
}
