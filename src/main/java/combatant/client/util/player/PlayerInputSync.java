/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.world.entity.player.Input;

/** Pure reconciliation between vanilla's recorded input and the packet actually delivered. */
public final class PlayerInputSync {
    private PlayerInputSync() {
    }

    public static boolean needsRecordedInputCorrection(boolean deliveredDuringSend,
                                                       Input recorded,
                                                       Input delivered) {
        return deliveredDuringSend && recorded != null && delivered != null && !recorded.equals(delivered);
    }

    public static Input reconcileRecordedInput(boolean deliveredDuringSend,
                                               Input recorded,
                                               Input delivered) {
        return needsRecordedInputCorrection(deliveredDuringSend, recorded, delivered)
                ? delivered : recorded;
    }
}
