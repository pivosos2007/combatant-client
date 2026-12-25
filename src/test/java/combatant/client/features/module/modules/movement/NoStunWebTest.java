/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.EnumValue;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

final class NoStunWebTest {

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void itemUseSpeedInterpolatesTheActualSlowdownWithoutBoostingNormalInput() {
        assertEquals(0.2F, NoStun.itemUseMultiplier(0.2F, 0.0F));
        assertEquals(0.6F, NoStun.itemUseMultiplier(0.2F, 0.5F), 1e-6F);
        assertEquals(0.8F, NoStun.itemUseMultiplier(0.6F, 0.5F), 1e-6F);
        assertEquals(1.0F, NoStun.itemUseMultiplier(0.6F, 1.0F));
        assertEquals(1.0F, NoStun.itemUseMultiplier(1.0F, 0.75F));
        assertEquals(1.2F, NoStun.itemUseMultiplier(1.2F, 1.0F));
        assertEquals(0.6F, NoStun.itemUseMultiplier(0.6F, Float.NaN));
    }

    @Test
    void hurtStunSnapshotDoesNotReviveReleasedKeys() {
        Input previous = new Input(true, false, true, false, true, true, true);
        Input held = new Input(false, false, true, false, false, false, false);

        assertEquals(held, NoStun.sanitizeHurtStunInput(previous, held, false));
    }

    @Test
    void hurtStunSnapshotUsesCurrentJumpAndSneak() {
        Input previous = new Input(true, false, false, false, false, false, true);
        Input held = new Input(true, false, false, true, true, true, true);

        assertEquals(new Input(true, false, false, false, true, true, false),
                NoStun.sanitizeHurtStunInput(previous, held, true));
    }

    @Test
    void webContactExcludesFacesThatOnlyTouchTheBox() {
        assertEquals(List.of(new BlockPos(-1, 64, -1)), NoStun.collectIntersectingWebPositions(
                new AABB(-1, 64, -1, 0, 65, 0), pos -> true));
    }

    @Test
    void vulcanWebDecisionSurvivesMultipleContactsButResetsOnWorldChange() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoStunWebTest");
        NoStun module = new NoStun();
        try {
            var budget = NoStun.class.getDeclaredField("vulcan297WebBudget");
            budget.setAccessible(true);
            var jumpTicks = NoStun.class.getDeclaredField("vulcan297SlownessJumpTicks");
            jumpTicks.setAccessible(true);
            assertTrue(module.shouldUseFullVulcan297WebBypass(10));
            budget.setDouble(module, 7.0);
            assertTrue(module.shouldUseFullVulcan297WebBypass(10));
            assertFalse(module.shouldUseFullVulcan297WebBypass(11));
            jumpTicks.setInt(module, 4);

            var change = NoStun.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            change.setAccessible(true);
            change.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertEquals(0.0, budget.getDouble(module));
            assertEquals(0, jumpTicks.getInt(module));
            assertTrue(module.shouldUseFullVulcan297WebBypass(11));
        } finally {
            module.toggleBind().detach();
        }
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
    void grimWebRespectsManualMiningAndForeignLeases() {
        assertTrue(NoStun.grimWebOwnershipAllowed(false, false, false, false));
        assertTrue(NoStun.grimWebOwnershipAllowed(true, true, false, false));
        assertFalse(NoStun.grimWebOwnershipAllowed(true, false, false, false));
        assertFalse(NoStun.grimWebOwnershipAllowed(false, false, true, false));
        assertFalse(NoStun.grimWebOwnershipAllowed(true, true, false, true));
    }

    @Test
    void grimWebAndHurtStateResetOnWorldChangeAndDisable() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoStunWebTest");
        NoStun module = new NoStun();
        try {
            var input = NoStun.class.getDeclaredField("lastHurtInput");
            var change = NoStun.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            input.setAccessible(true);
            change.setAccessible(true);
            Input held = new Input(true, false, false, false, false, false, true);
            input.set(module, held);
            assertNull(module.hurtStunInput(null, held));
            assertNull(input.get(module));
            assertTrue(module.claimGrimWebTick(41));
            assertFalse(module.claimGrimWebTick(41));
            assertTrue(module.claimGrimWebTick(42));
            for (WorldChangeEvent.Reason reason : WorldChangeEvent.Reason.values()) {
                assertFalse(module.claimGrimWebTick(42));
                input.set(module, held);
                change.invoke(module, new WorldChangeEvent(reason, null));
                assertTrue(module.claimGrimWebTick(42));
                assertNull(input.get(module));
            }
            assertTrue(module.claimGrimWebTick(43));
            input.set(module, held);
            module.onDisable();
            assertTrue(module.claimGrimWebTick(43));
            assertNull(input.get(module));
        } finally {
            module.toggleBind().detach();
        }
    }

    @Test
    void grimWebBreakNeedsBothActionsBeforeMovement() {
        assertTrue(NoStun.grimWebActionsAllowed(false, true, true));
        assertFalse(NoStun.grimWebActionsAllowed(true, true, true));
        assertFalse(NoStun.grimWebActionsAllowed(false, false, true));
        assertFalse(NoStun.grimWebActionsAllowed(false, true, false));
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

    @Test
    @SuppressWarnings("unchecked")
    void grimWebTimingGuardTracksActiveTargetAndRecentFinish() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("NoStunWebTest");
        NoStun module = new NoStun();
        try {
            var mode = (EnumValue<NoStun.Mode>) module.getConfigValues().stream()
                    .filter(v -> v.getName().equals("noStunMode")).findFirst().orElseThrow();
            var targetField = NoStun.class.getDeclaredField("grimWebTarget");
            var finishedField = NoStun.class.getDeclaredField("grimWebBreakFinishedTick");
            targetField.setAccessible(true);
            finishedField.setAccessible(true);
            BlockPos web = new BlockPos(1, 64, 1);
            BlockPos other = new BlockPos(2, 64, 1);

            assertFalse(module.ownsGrimWebBreak(web));
            assertFalse(module.shouldKeepGrimWebBreakTiming(web, 10));

            mode.set(NoStun.Mode.GRIM);
            module.setEnabled(true);
            assertFalse(module.ownsGrimWebBreak(null));
            assertFalse(module.ownsGrimWebBreak(web));

            targetField.set(module, web);
            assertTrue(module.ownsGrimWebBreak(web));
            assertFalse(module.ownsGrimWebBreak(other));
            assertTrue(module.shouldKeepGrimWebBreakTiming(web, 10));
            assertTrue(module.shouldKeepGrimWebBreakTiming(other, 10),
                    "An active Grim web target must keep NoDelay from stripping timing for other positions");

            targetField.set(module, null);
            finishedField.setInt(module, 100);
            assertTrue(module.shouldKeepGrimWebBreakTiming(web, 100));
            assertTrue(module.shouldKeepGrimWebBreakTiming(web, 110));
            assertFalse(module.shouldKeepGrimWebBreakTiming(web, 111));

            mode.set(NoStun.Mode.NORMAL);
            assertFalse(module.ownsGrimWebBreak(web));
            assertFalse(module.shouldKeepGrimWebBreakTiming(web, 100));
        } finally {
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    @Test
    void grimWebDelayProtectionAndFinishDetectionBoundaries() {
        assertFalse(NoStun.grimWebBreakDelayProtected(Integer.MIN_VALUE, 0));
        assertFalse(NoStun.grimWebBreakDelayProtected(100, 99));
        assertTrue(NoStun.grimWebBreakDelayProtected(100, 100));
        assertTrue(NoStun.grimWebBreakDelayProtected(100, 110));
        assertFalse(NoStun.grimWebBreakDelayProtected(100, 111));

        assertEquals(Integer.MIN_VALUE, NoStun.grimWebBreakFinishedTickAfterTarget(Integer.MIN_VALUE, false, false, 55));
        assertEquals(Integer.MIN_VALUE, NoStun.grimWebBreakFinishedTickAfterTarget(Integer.MIN_VALUE, true, true, 55));
        assertEquals(77, NoStun.grimWebBreakFinishedTickAfterTarget(Integer.MIN_VALUE, true, false, 77));
        assertEquals(55, NoStun.grimWebBreakFinishedTickAfterTarget(55, false, false, 77));
    }
}
