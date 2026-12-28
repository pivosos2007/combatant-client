/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AntiHungerSprintSpoofTest {
    @Test
    void stripSprintClearsOnlyTheSprintBit() {
        Input sprinting = new Input(true, false, true, false, true, true, true);
        Input sanitized = AntiHunger.stripSprint(sprinting);
        assertTrue(sanitized.forward());
        assertTrue(sanitized.left());
        assertTrue(sanitized.jump());
        assertTrue(sanitized.shift());
        assertFalse(sanitized.backward());
        assertFalse(sanitized.right());
        assertFalse(sanitized.sprint(), "Input sprint state must match suppressed sprint commands");
    }

    @Test
    void stripSprintLeavesIdleAndNullInputsUntouched() {
        Input idle = new Input(false, false, false, false, false, false, false);
        assertSame(idle, AntiHunger.stripSprint(idle));
        assertNull(AntiHunger.stripSprint(null));
    }

    @Test
    void groundSpoofSkipsFallingFlightAndVehicles() {
        assertTrue(AntiHunger.shouldSpoofGround(true, 0.0f, false, false));
        assertTrue(AntiHunger.shouldSpoofGround(true, 1.99f, false, false));
        assertFalse(AntiHunger.shouldSpoofGround(false, 0.0f, false, false));
        assertFalse(AntiHunger.shouldSpoofGround(true, 2.0f, false, false));
        assertFalse(AntiHunger.shouldSpoofGround(true, 0.0f, true, false));
        assertFalse(AntiHunger.shouldSpoofGround(true, 0.0f, false, true));
    }

    @Test
    void wireSprintSyncOnlyRunsWhenLocalAndWireStateDiffer() {
        assertNull(AntiHunger.syncSprintAction(false, false));
        assertNull(AntiHunger.syncSprintAction(true, true));
        assertEquals(ServerboundPlayerCommandPacket.Action.START_SPRINTING,
                AntiHunger.syncSprintAction(true, false));
        assertEquals(ServerboundPlayerCommandPacket.Action.STOP_SPRINTING,
                AntiHunger.syncSprintAction(false, true));
    }
}
