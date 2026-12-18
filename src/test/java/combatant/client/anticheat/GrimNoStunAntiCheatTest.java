/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.features.module.modules.movement.NoStun;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class GrimNoStunAntiCheatTest {

    @Test
    void grimNoSlowHelperRequiresGrimModeConsumableAndNonZeroEatSpeed() {
        assertTrue(NoStun.shouldSendGrimNoSlow(true, NoStun.Mode.GRIM, true, 1.0f, true, true, false));
        assertFalse(NoStun.shouldSendGrimNoSlow(true, NoStun.Mode.NORMAL, true, 1.0f, true, true, false));
        assertFalse(NoStun.shouldSendGrimNoSlow(true, NoStun.Mode.GRIM, true, 0.0f, true, true, false));
        assertFalse(NoStun.shouldSendGrimNoSlow(true, NoStun.Mode.GRIM, true, 1.0f, true, false, false));
        assertEquals(InteractionHand.OFF_HAND, NoStun.oppositeHand(InteractionHand.MAIN_HAND));
        assertEquals(InteractionHand.MAIN_HAND, NoStun.oppositeHand(InteractionHand.OFF_HAND));
    }

    @Test
    void grimNoSlowUseItemAndCobwebBreakPacketsPassGrimAcProfile() {
        BlockPos webPos = new BlockPos(0, 64, 0);

        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            float yaw = 200.0f;
            float pitch = 12.0f;

            // Tick 0: Grim food NoSlow offhand USE_ITEM in PRE_MOVE with matching unwrapped MovePlayer
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.OFF_HAND, 1, yaw, pitch));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, yaw, pitch);
            session.advanceTick();

            // Tick 1: Grim cobweb START_DESTROY_BLOCK + STOP_DESTROY_BLOCK with Direction.UP in PRE_MOVE
            session.sendPacket(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, webPos, Direction.UP));
            session.sendPacket(new ServerboundPlayerActionPacket(
                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, webPos, Direction.UP));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, yaw, pitch);
            session.advanceTick();
        });

        assertTrue(report.passed(), () -> "Grim NoStun sequence violated GrimAC:\n" + report.summary());
    }
}
