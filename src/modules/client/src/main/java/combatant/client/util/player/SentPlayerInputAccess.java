/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.world.entity.player.Input;

/**
 * Exposes the play connection's delivered input packet to the local player's
 * vanilla last-sent input cache so synthetic or rewritten serverbound input
 * packets keep change-only transmission consistent with the server state.
 */
public interface SentPlayerInputAccess {
    /** Records that {@code input} actually left through the active play connection. */
    void combatant$noteDeliveredInput(Input input);
}
