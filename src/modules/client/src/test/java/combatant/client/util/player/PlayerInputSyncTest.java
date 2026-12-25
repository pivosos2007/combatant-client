/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PlayerInputSyncTest {
    private static final Input MOVING = new Input(true, false, false, false, false, false, false);

    @Test
    void correctionOnlyAppliesWhenADifferentPacketWasDeliveredDuringSendChanges() {
        assertFalse(PlayerInputSync.needsRecordedInputCorrection(false, MOVING, Input.EMPTY));
        assertFalse(PlayerInputSync.needsRecordedInputCorrection(true, MOVING, MOVING));
        assertFalse(PlayerInputSync.needsRecordedInputCorrection(true, Input.EMPTY, Input.EMPTY));
        assertTrue(PlayerInputSync.needsRecordedInputCorrection(true, MOVING, Input.EMPTY));
    }

    @Test
    void reconcileKeepsDeliveredInputInsteadOfCancelledVanillaInput() {
        assertEquals(Input.EMPTY, PlayerInputSync.reconcileRecordedInput(true, MOVING, Input.EMPTY));
        assertSame(MOVING, PlayerInputSync.reconcileRecordedInput(true, MOVING, MOVING));
        assertSame(MOVING, PlayerInputSync.reconcileRecordedInput(false, MOVING, Input.EMPTY));
    }
}
