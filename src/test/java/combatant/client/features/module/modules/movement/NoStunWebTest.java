/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.EnumValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoStunWebTest {

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void normalAndGrimModesNeverBlockWebJump() {
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.NORMAL, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.GRIM, true, true, true));
    }

    @Test
    void vulcan297BlocksWebJumpOnlyWhenEnabledAndInsideWeb() {
        assertTrue(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(false, NoStun.Mode.VULCAN_297, true, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, false, true, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, false, true));
        assertFalse(NoStun.shouldBlockWebJump(true, NoStun.Mode.VULCAN_297, true, true, false));
    }

    @Test
    void grimWebBreakEnforcesModeSettingsAndMultiActionsGate() {
        assertTrue(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.GRIM, true, true, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(false, NoStun.Mode.GRIM, true, true, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.NORMAL, true, true, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.VULCAN_297, true, true, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.GRIM, false, true, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.GRIM, true, false, false, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.GRIM, true, true, true, true));
        assertFalse(NoStun.shouldAttemptGrimWebBreak(true, NoStun.Mode.GRIM, true, true, false, false));
    }

    @Test
    void grimWebMiningPlanUsesSilentRotationAndAllowsBareHandFallback() {
        BlockInteractionPipeline.RotationPlan rotation = NoStun.grimWebRotationPlan();
        assertTrue(rotation.enabled());
        assertTrue(rotation.resetTicks() >= 2);
        assertEquals(MovementCorrection.SILENT, rotation.movementCorrection());

        BlockInteractionPipeline.MiningPlan mining = NoStun.grimWebMiningPlan(4.5);
        assertEquals(4.5, mining.range(), 1e-6);
        assertEquals(0.0, mining.wallRange(), 1e-6);
        assertTrue(mining.autoTool());
        assertFalse(mining.requireCorrectTool());
        assertFalse(mining.requireSuitableTool());
        assertEquals(MovementCorrection.SILENT, mining.rotation().movementCorrection());
    }

    @Test
    void collectIntersectingWebPositionsFindsCobwebsWithinPlayerBox() {
        BlockPos webFeet = new BlockPos(0, 64, 0);
        BlockPos webHead = new BlockPos(0, 65, 0);
        BlockPos farWeb = new BlockPos(3, 64, 0);
        Set<BlockPos> webs = Set.of(webFeet, webHead, farWeb);

        List<BlockPos> found = NoStun.collectIntersectingWebPositions(
                new AABB(0.2, 64.0, 0.2, 0.8, 65.8, 0.8),
                webs::contains
        );
        assertEquals(List.of(webFeet, webHead), found);
    }

    @Test
    @SuppressWarnings("unchecked")
    void isGrimWebBreakEnabledReflectsModuleAndModeState() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoStunWebTest");
        NoStun module = new NoStun();
        try {
            var mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
            mode.set(NoStun.Mode.GRIM);
            assertFalse(module.isGrimWebBreakEnabled());
            module.setEnabled(true);
            assertTrue(module.isGrimWebBreakEnabled());
            mode.set(NoStun.Mode.NORMAL);
            assertFalse(module.isGrimWebBreakEnabled());
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }
}
