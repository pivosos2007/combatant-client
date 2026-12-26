/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.modules.combat.AutoCrystal;
import combatant.client.runtime.ClientRuntime;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.player.inventory.InventoryActionKind;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoCrystalRayFaceTest {
    private static final BlockPos BLOCK = new BlockPos(0, -61, 4);
    private static final Vec3 EYE = new Vec3(0.5, -58.38, 0.5);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("AutoCrystalRayFaceTest setup");
        RotationManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
    }

    private static Vec3 toward(Vec3 point) {
        return point.subtract(EYE).normalize();
    }

    @Test
    void rayHittingTopFaceMatchesUp() {
        Vec3 dir = toward(new Vec3(0.5, -60.0, 4.5));
        assertTrue(AutoCrystalInteractionUtil.rayEntersFace(EYE, dir, BLOCK, Direction.UP, 6.0));
    }

    @Test
    void rayHittingTopFaceDoesNotMatchOtherFace() {
        Vec3 dir = toward(new Vec3(0.5, -60.0, 4.5));
        assertFalse(AutoCrystalInteractionUtil.rayEntersFace(EYE, dir, BLOCK, Direction.NORTH, 6.0));
    }

    @Test
    void rayHittingNearSideFaceMatchesNorth() {
        Vec3 dir = toward(new Vec3(0.5, -60.5, 4.0));
        assertTrue(AutoCrystalInteractionUtil.rayEntersFace(EYE, dir, BLOCK, Direction.NORTH, 6.0));
    }

    @Test
    void directionMagnitudeCannotExtendReachAndZeroDirectionIsNotAnAttack() {
        AABB crystal = new AABB(-1, -1, 3, 1, 1, 5);
        Vec3 forward = new Vec3(0, 0, 10);
        assertFalse(AutoCrystalInteractionUtil.rayHitsBox(Vec3.ZERO, forward, crystal, 2.99));
        assertTrue(AutoCrystalInteractionUtil.rayHitsBox(Vec3.ZERO, forward, crystal, 3.1));
        assertFalse(AutoCrystalInteractionUtil.rayHitsBox(crystal.getCenter(), Vec3.ZERO, crystal, 3));
        assertFalse(AutoCrystalInteractionUtil.rayEntersFace(EYE, toward(Vec3.atCenterOf(BLOCK)).scale(10),
                BLOCK, Direction.NORTH, 1));
    }

    @Test
    void aMissOrNearerBlockCannotAuthorizeAPlannedClick() {
        Vec3 top = new Vec3(0.5, -60, 4.5);
        BlockHitResult planned = new BlockHitResult(top, Direction.UP, BLOCK, false);
        BlockHitResult obstruction = new BlockHitResult(top.add(0, 1, 0), Direction.UP, BLOCK.above(), false);
        assertTrue(AutoCrystalInteractionUtil.matchesClick(planned, BLOCK, Direction.UP));
        assertFalse(AutoCrystalInteractionUtil.matchesClick(obstruction, BLOCK, Direction.UP));
        assertFalse(AutoCrystalInteractionUtil.matchesClick(planned, BLOCK, Direction.NORTH));
        assertFalse(AutoCrystalInteractionUtil.matchesClick(BlockHitResult.miss(top, Direction.UP, BLOCK),
                BLOCK, Direction.UP));
        assertFalse(AutoCrystalInteractionUtil.matchesClick(
                new BlockHitResult(top, Direction.UP, BLOCK, true), BLOCK, Direction.UP));
    }

    @Test
    void rayMissingBlockOrOutOfRangeFails() {
        assertFalse(AutoCrystalInteractionUtil.rayEntersFace(EYE, new Vec3(0, 1, 0), BLOCK, Direction.UP, 6.0));
        Vec3 dir = toward(new Vec3(0.5, -60.0, 4.5));
        assertFalse(AutoCrystalInteractionUtil.rayEntersFace(EYE, dir, BLOCK, Direction.UP, 1.0));
    }

    @Test
    void nonGrimModeHonorsFullConfiguredRangesAndStrictModeClampsToVanilla() {
        assertEquals(6.0f, AutoCrystalInteractionUtil.effectiveRange(6.0f, 4.5, false));
        assertEquals(5.5f, AutoCrystalInteractionUtil.effectiveRange(5.5f, 3.0, false));
        assertEquals(5.0f, AutoCrystalInteractionUtil.effectiveRange(5.0f, 4.5, false));

        assertEquals(4.5f, AutoCrystalInteractionUtil.effectiveRange(6.0f, 4.5, true));
        assertEquals(3.0f, AutoCrystalInteractionUtil.effectiveRange(5.5f, 3.0, true));
        assertEquals(2.5f, AutoCrystalInteractionUtil.effectiveRange(2.5f, 4.5, true));

        assertEquals(0.0f, AutoCrystalInteractionUtil.effectiveRange(0.0f, 4.5, false));
        assertEquals(0.0f, AutoCrystalInteractionUtil.effectiveRange(-2.0f, 4.5, true));
        assertEquals(0.0f, AutoCrystalInteractionUtil.effectiveRange(Float.NaN, 4.5, false));
    }

    @Test
    void invalidVanillaReachFailsClosedOnlyInStrictMode() {
        for (double cap : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertEquals(0f, AutoCrystalInteractionUtil.effectiveRange(6f, cap, true));
            assertEquals(6f, AutoCrystalInteractionUtil.effectiveRange(6f, cap, false));
        }
    }

    @Test
    void invalidPredictionsCannotPassExplosionDistanceFilter() {
        assertFalse(AutoCrystalDamageRules.inBlastRange(null, Vec3.ZERO));
        assertFalse(AutoCrystalDamageRules.inBlastRange(new Vec3(Double.NaN, 0, 0), Vec3.ZERO));
        assertTrue(AutoCrystalDamageRules.inBlastRange(new Vec3(12, 0, 0), Vec3.ZERO));
        assertFalse(AutoCrystalDamageRules.inBlastRange(new Vec3(12.01, 0, 0), Vec3.ZERO));
    }

    @Test
    void selectionRejectsInvalidEstimatesAndPrefersSaferTies() {
        var safe = new AutoCrystalPlaceData(BLOCK, null, 8f, 1f);
        var risky = new AutoCrystalPlaceData(BLOCK, null, 8f, 1.5f);
        var invalid = new AutoCrystalPlaceData(BLOCK, null, Float.POSITIVE_INFINITY, 0f);
        var unknown = new AutoCrystalPlaceData(BLOCK, null, 10f, Float.NaN);
        assertEquals(safe, AutoCrystalSelectionUtil.selectBest(List.of(risky, safe, invalid, unknown), null, 4, 2));
        assertNull(AutoCrystalSelectionUtil.selectBest(List.of(invalid, unknown), null, 4, 2));
    }

    @Test
    void baseRankingPreservesSmallSelfDamageSavingsInEitherOrder() {
        var safe = new AutoCrystalBasePlanner.BaseData(BLOCK, null, 9.5f, 2f);
        var peak = new AutoCrystalBasePlanner.BaseData(BLOCK, null, 10f, 2.5f);
        assertEquals(safe, AutoCrystalSelectionUtil.rank(List.of(safe, peak), data -> true, 0f, 20f));
        assertEquals(safe, AutoCrystalSelectionUtil.rank(List.of(peak, safe), data -> true, 0f, 20f));
    }

    @Test
    void nearTieSavingsPreserveDamageThatDepletesTargetHealth() {
        var peak = new AutoCrystalPlaceData(BLOCK, null, 10f, 5f);
        var safer = new AutoCrystalPlaceData(BLOCK, null, 9.75f, 3f);
        var safest = new AutoCrystalPlaceData(BLOCK, null, 9.5f, 1f);

        assertEquals(safer, AutoCrystalSelectionUtil.rank(List.of(peak, safer, safest), data -> true, 1f, 9.75f));
        assertEquals(safer, AutoCrystalSelectionUtil.rank(List.of(safest, safer, peak), data -> true, 1f, 9.75f));
        assertEquals(safest, AutoCrystalSelectionUtil.rank(List.of(peak, safer, safest), data -> true, 1f, 11f));
    }

    @Test
    void successiveNearTiesCannotDriftAwayFromPeakDamage() {
        var peak = new AutoCrystalPlaceData(BLOCK, null, 10f, 5f);
        var close = new AutoCrystalPlaceData(BLOCK, null, 9.2f, 3f);
        var low = new AutoCrystalPlaceData(BLOCK, null, 8.4f, 1f);
        assertEquals(close, AutoCrystalSelectionUtil.selectBest(List.of(peak, close, low), null, 4, 2));
        assertEquals(close, AutoCrystalSelectionUtil.selectBest(List.of(low, close, peak), null, 4, 2));
    }

    @Test
    void nonGrimThroughWallPlaceFallbackHonorsWallRangeAndValidHitFace() {
        // Distance from EYE (0.5, -58.38, 0.5) to BLOCK top center (0.5, -60.0, 4.5) is ~4.316
        BlockHitResult hit = AutoCrystalInteractionUtil.wallFallbackInteract(EYE, BLOCK, 6.0f, 5.0f);
        assertNotNull(hit);
        assertEquals(BLOCK, hit.getBlockPos());
        assertEquals(Direction.UP, hit.getDirection());
        assertTrue(AutoCrystalInteractionUtil.isValidHitVecOnFace(BLOCK, hit.getDirection(), hit.getLocation()));

        assertNull(AutoCrystalInteractionUtil.wallFallbackInteract(EYE, BLOCK, 6.0f, 4.0f));
        assertNull(AutoCrystalInteractionUtil.wallFallbackInteract(EYE, BLOCK, 4.0f, 6.0f));
        assertNull(AutoCrystalInteractionUtil.wallFallbackInteract(EYE, BLOCK, 6.0f, 0.0f));

        // When eye is below BLOCK, fallback selects a visible side/bottom face rather than hidden UP
        Vec3 belowEye = new Vec3(0.5, -62.5, 0.5);
        BlockHitResult belowHit = AutoCrystalInteractionUtil.wallFallbackInteract(belowEye, BLOCK, 6.0f, 5.0f);
        assertNotNull(belowHit);
        assertTrue(belowHit.getDirection() == Direction.DOWN || belowHit.getDirection() == Direction.NORTH);
        assertTrue(AutoCrystalInteractionUtil.isValidHitVecOnFace(BLOCK, belowHit.getDirection(), belowHit.getLocation()));
    }

    @Test
    void nonGrimThroughWallBreakAimHonorsBreakWallRangeBeyondVanillaReach() {
        AABB crystalBox = AutoCrystalInteractionUtil.predictedCrystalBox(new BlockPos(0, -61, 5));
        // Nearest face at z=5 is 4.5 blocks away from EYE (0.5, -58.38, 0.5), exceeding vanilla 3.0 reach
        Vec3 aim = AutoCrystalInteractionUtil.wallFallbackBreakAim(EYE, crystalBox, 5.5, 5.0);
        assertNotNull(aim);
        assertTrue(AutoCrystalInteractionUtil.rayHitsBox(EYE, aim.subtract(EYE), crystalBox, 5.0));

        assertNull(AutoCrystalInteractionUtil.wallFallbackBreakAim(EYE, crystalBox, 5.5, 4.0));
        assertNull(AutoCrystalInteractionUtil.wallFallbackBreakAim(EYE, crystalBox, 4.0, 5.5));
        assertNull(AutoCrystalInteractionUtil.wallFallbackBreakAim(EYE, crystalBox, 5.5, 0.0));
    }

    @Test
    @SuppressWarnings("unchecked")
    void moduleModeCadenceAndRangesDifferentiateNormalAndStrictGrim() throws Exception {
        AutoCrystal module = new AutoCrystal();
        try {
            BooleanValue strictInteractions = findConfigValue(module, "strict_interactions", BooleanValue.class);
            EnumValue<AutoCrystalPlacementMode> placementMode =
                    findConfigValue(module, "autocrystalPlacementMode", EnumValue.class);
            NumberValue<Float> placeRange = findConfigValue(module, "autocrystalPlaceRange", NumberValue.class);
            NumberValue<Float> wallRange = findConfigValue(module, "autocrystalWallRange", NumberValue.class);
            NumberValue<Float> breakRange = findConfigValue(module, "autocrystalBreakRange", NumberValue.class);
            NumberValue<Float> breakWallRange = findConfigValue(module, "autocrystalBreakWallRange", NumberValue.class);

            strictInteractions.set(false);
            placementMode.set(AutoCrystalPlacementMode.DEFAULT);
            placeRange.set(6.0f);
            wallRange.set(5.0f);
            breakRange.set(5.5f);
            breakWallRange.set(4.5f);

            Method isStrictMode = AutoCrystal.class.getDeclaredMethod("isStrictMode");
            isStrictMode.setAccessible(true);
            Method effPlaceRange = AutoCrystal.class.getDeclaredMethod("effPlaceRange");
            effPlaceRange.setAccessible(true);
            Method effWallRange = AutoCrystal.class.getDeclaredMethod("effWallRange");
            effWallRange.setAccessible(true);
            Method effBreakRange = AutoCrystal.class.getDeclaredMethod("effBreakRange");
            effBreakRange.setAccessible(true);
            Method effBreakWallRange = AutoCrystal.class.getDeclaredMethod("effBreakWallRange");
            effBreakWallRange.setAccessible(true);
            Method acted = AutoCrystal.class.getDeclaredMethod("acted");
            acted.setAccessible(true);
            Method markActed = AutoCrystal.class.getDeclaredMethod("markActed");
            markActed.setAccessible(true);
            Method allowed = AutoCrystal.class.getDeclaredMethod("actionAllowed", InventoryActionKind.class);
            allowed.setAccessible(true);

            // Normal / Non-Grim mode honors full ranges and allows place+break in one tick
            assertFalse((boolean) isStrictMode.invoke(module));
            // With no live player the strict packet window cannot admit an action.
            assertTrue((boolean) allowed.invoke(module, InventoryActionKind.BLOCK_INTERACT));
            assertTrue((boolean) allowed.invoke(module, InventoryActionKind.ATTACK_ENTITY));
            assertEquals(6.0f, (float) effPlaceRange.invoke(module));
            assertEquals(5.0f, (float) effWallRange.invoke(module));
            assertEquals(5.5f, (float) effBreakRange.invoke(module));
            assertEquals(4.5f, (float) effBreakWallRange.invoke(module));
            markActed.invoke(module);
            assertFalse((boolean) acted.invoke(module));

            // Strict interactions toggle activates Grim MultiActionsF 1-action-per-tick
            strictInteractions.set(true);
            assertTrue((boolean) isStrictMode.invoke(module));
            assertFalse((boolean) allowed.invoke(module, InventoryActionKind.BLOCK_INTERACT));
            assertTrue((boolean) acted.invoke(module));

            // STRICT placementMode activates Grim enforcement even when strictInteractions is false
            strictInteractions.set(false);
            placementMode.set(AutoCrystalPlacementMode.STRICT);
            assertTrue((boolean) isStrictMode.invoke(module));
            assertFalse((boolean) allowed.invoke(module, InventoryActionKind.ATTACK_ENTITY));
            assertTrue((boolean) acted.invoke(module));
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void disableAndWorldChangeCleanlyResetAutoCrystalState() throws Exception {
        AutoCrystal module = new AutoCrystal();
        try {
            Field renderPositionsField = AutoCrystal.class.getDeclaredField("renderPositions");
            renderPositionsField.setAccessible(true);
            Field lastActionIntervalField = AutoCrystal.class.getDeclaredField("lastActionInterval");
            lastActionIntervalField.setAccessible(true);
            Method onWorldChange = AutoCrystal.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            onWorldChange.setAccessible(true);
            Method markActed = AutoCrystal.class.getDeclaredMethod("markActed");
            markActed.setAccessible(true);
            Method update = RotationManager.class.getDeclaredMethod("update", Rotation.class);
            update.setAccessible(true);

            @SuppressWarnings("unchecked")
            Map<BlockPos, Long> renderPositions = (Map<BlockPos, Long>) renderPositionsField.get(module);

            module.setEnabled(true);
            module.markPlaced(BLOCK, 12.0f, 3.0f, new Vec3(0.5, -60.0, 4.5));
            markActed.invoke(module);
            RotationManager.INSTANCE.setRotationTarget(
                    new RotationTarget(new Rotation(10.0f, 20.0f), null, List.of(),
                            2, 0.5f, true, MovementCorrection.SILENT, null),
                    35, module);
            update.invoke(RotationManager.INSTANCE, new Rotation(0.0f, 0.0f, true));
            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));
            assertFalse(renderPositions.isEmpty());

            onWorldChange.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
            assertTrue(renderPositions.isEmpty());
            assertEquals(-1, lastActionIntervalField.getInt(module));
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));

            module.markPlaced(BLOCK, 12.0f, 3.0f, new Vec3(0.5, -60.0, 4.5));
            module.onDisable();
            assertTrue(renderPositions.isEmpty());
            assertEquals(-1, lastActionIntervalField.getInt(module));
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));

            module.markPlaced(BLOCK, 12.0f, 3.0f, new Vec3(0.5, -60.0, 4.5));
            onWorldChange.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
            assertTrue(renderPositions.isEmpty());
            assertEquals(-1, lastActionIntervalField.getInt(module));
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void serverCorrectionPauseAndContainerStateGateAutoCrystalActions() throws Exception {
        Method pauseUntil = AutoCrystal.class.getDeclaredMethod("correctionPauseUntil", int.class, int.class);
        pauseUntil.setAccessible(true);
        Method pauseActive = AutoCrystal.class.getDeclaredMethod("correctionPauseActive", int.class, int.class);
        pauseActive.setAccessible(true);
        Method containerBusy = AutoCrystal.class.getDeclaredMethod("containerBusy", boolean.class, boolean.class, boolean.class);
        containerBusy.setAccessible(true);

        assertEquals(110, (int) pauseUntil.invoke(null, 100, 10));
        assertEquals(100, (int) pauseUntil.invoke(null, 100, -5));
        assertTrue((boolean) pauseActive.invoke(null, 100, 110));
        assertTrue((boolean) pauseActive.invoke(null, 109, 110));
        assertFalse((boolean) pauseActive.invoke(null, 110, 110));
        assertFalse((boolean) pauseActive.invoke(null, 0, Integer.MIN_VALUE));

        assertFalse((boolean) containerBusy.invoke(null, false, false, false));
        assertTrue((boolean) containerBusy.invoke(null, true, false, false));
        assertTrue((boolean) containerBusy.invoke(null, false, true, false));
        assertTrue((boolean) containerBusy.invoke(null, false, false, true));

        AutoCrystal module = new AutoCrystal();
        try {
            Field pauseField = AutoCrystal.class.getDeclaredField("correctionPauseUntilTick");
            pauseField.setAccessible(true);
            Method reset = AutoCrystal.class.getDeclaredMethod("resetCombatContext");
            reset.setAccessible(true);
            pauseField.setInt(module, 250);
            reset.invoke(module);
            assertEquals(Integer.MIN_VALUE, pauseField.getInt(module));
            pauseField.setInt(module, 250);
            module.onDisable();
            assertEquals(Integer.MIN_VALUE, pauseField.getInt(module));
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void obsidianBasePlacementRejectsInteractiveSupports() {
        assertTrue(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.OBSIDIAN.defaultBlockState()));
        assertTrue(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.STONE.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.CRAFTING_TABLE.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.CHEST.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.NOTE_BLOCK.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.RESPAWN_ANCHOR.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.OAK_DOOR.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.OAK_TRAPDOOR.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.OAK_FENCE_GATE.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.STONE_BUTTON.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.LEVER.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.OAK_SLAB.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(Blocks.AIR.defaultBlockState()));
        assertFalse(AutoCrystalInteractionUtil.inertPlacementSupport(null));
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(AutoCrystal module, String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }

    private static void detachModule(AutoCrystal module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
