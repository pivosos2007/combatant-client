/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.combat;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.VirtualPlayerState;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.actions.PlaceBlockAction;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementExecutor;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.automation.placement.PlacementTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.placer.BlockPlacer;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatPlacementTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void webMayCoverTargetButNotThePlacingPlayerOrAStalePrediction() {
        BlockPos feet = new BlockPos(-2, 64, 0);
        AABB self = new AABB(-1, 64, 0, -0.4, 65.8, 0.6);
        assertTrue(CombatPlacement.webCell(feet, feet, true, self));
        assertTrue(CombatPlacement.webCell(feet.above(), feet, true, self));
        assertFalse(CombatPlacement.webCell(feet.above(), feet, false, self));
        assertFalse(CombatPlacement.webCell(feet, feet.west(), true, self));
        assertFalse(CombatPlacement.webCell(feet, feet, true, self.move(-0.01, 0, 0)));
    }

    @Test
    void roofOnOpenGroundGetsASupportedPathOutsideTheTargetBody() {
        BlockPos feet = new BlockPos(4, 64, -2);
        List<BlockPos> path = CombatPlacement.trap(feet, AutoTrap.TrapMode.TOP, pos -> pos.y() >= 64);
        assertTrue(path.contains(feet.above(2)));
        assertFalse(path.contains(feet));
        assertFalse(path.contains(feet.above()));
        for (int i = 0; i < path.size(); i++) {
            BlockPos pos = path.get(i);
            assertTrue(pos.getY() == 64 || path.subList(0, i).stream().anyMatch(p ->
                    Math.abs(p.getX() - pos.getX()) + Math.abs(p.getY() - pos.getY())
                            + Math.abs(p.getZ() - pos.getZ()) == 1));
        }
    }

    @Test
    void autoWebAndAutoTrapDisallowOpenInventoryAndUsingItemPlacement() throws Exception {
        AutoWeb autoWeb = new AutoWeb();
        AutoTrap autoTrap = new AutoTrap();
        try {
            BlockPlacer webPlacer = readField(autoWeb, "blockPlacer", BlockPlacer.class);
            BlockPlacer trapPlacer = readField(autoTrap, "blockPlacer", BlockPlacer.class);

            assertFalse(readField(webPlacer, "ignoreOpenInventorySupplier", BooleanSupplier.class).getAsBoolean(),
                    "AutoWeb must not ignore open inventory screens");
            assertFalse(readField(webPlacer, "ignoreUsingItemSupplier", BooleanSupplier.class).getAsBoolean(),
                    "AutoWeb must not ignore item usage");

            assertFalse(readField(trapPlacer, "ignoreOpenInventorySupplier", BooleanSupplier.class).getAsBoolean(),
                    "AutoTrap must not ignore open inventory screens");
            assertFalse(readField(trapPlacer, "ignoreUsingItemSupplier", BooleanSupplier.class).getAsBoolean(),
                    "AutoTrap must not ignore item usage");

            PlacementConstraints webConstraints = invokeNoArg(autoWeb, "placementConstraints", PlacementConstraints.class);
            PlacementConstraints trapConstraints = invokeNoArg(autoTrap, "placementConstraints", PlacementConstraints.class);
            assertEquals(PlacementRotationMode.NORMAL, webConstraints.rotate());
            assertEquals(MovementCorrection.SILENT, webConstraints.movementCorrection());
            assertTrue(webConstraints.strict());
            assertEquals(PlacementRotationMode.NORMAL, trapConstraints.rotate());
            assertEquals(MovementCorrection.SILENT, trapConstraints.movementCorrection());
            assertTrue(trapConstraints.strict());

            int webPriority = readField(webPlacer, "priority", Integer.class);
            int trapPriority = readField(trapPlacer, "priority", Integer.class);
            assertTrue(webPriority > ActionPriority.BUILD && webPriority > ActionPriority.COMBAT,
                    "AutoWeb must outrank KillAura (10) and AutoCrystal (35): " + webPriority);
            assertTrue(trapPriority > ActionPriority.BUILD && trapPriority > ActionPriority.COMBAT,
                    "AutoTrap must outrank KillAura (10) and AutoCrystal (35): " + trapPriority);
            assertTrue(webPriority > trapPriority, "AutoWeb should take precedence over AutoTrap when both are enabled");
        } finally {
            autoWeb.toggleBind().detach();
            autoTrap.toggleBind().detach();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void autoTrapStillWantedIsNullSafeAndAutoWebTicksBlockPlacerInSeeking() throws Exception {
        AutoWeb autoWeb = new AutoWeb();
        AutoTrap autoTrap = new AutoTrap();
        try {
            assertEquals(AutoWeb.State.IDLE, autoWeb.currentState());
            BlockPlacer webPlacer = readField(autoWeb, "blockPlacer", BlockPlacer.class);
            webPlacer.enable();
            webPlacer.update(List.of()); // mimics SEEKING empty target queue
            long beforeTicks = readField(webPlacer, "tickCounter", Long.class);
            webPlacer.tick();
            long afterTicks = readField(webPlacer, "tickCounter", Long.class);
            assertEquals(beforeTicks + 1, afterTicks, "BlockPlacer tick should advance even when queue is empty");
            webPlacer.disable();

            Method stillWanted = AutoTrap.class.getDeclaredMethod("stillWanted", BlockPos.class);
            stillWanted.setAccessible(true);
            assertFalse((Boolean) stillWanted.invoke(autoTrap, new Object[]{null}));
            assertFalse((Boolean) stillWanted.invoke(autoTrap, new BlockPos(0, 64, 0)));

            BlockPlacer trapPlacer = readField(autoTrap, "blockPlacer", BlockPlacer.class);
            trapPlacer.enable((Predicate<BlockPos>) pos -> {
                try {
                    return (Boolean) stillWanted.invoke(autoTrap, pos);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
            Predicate<BlockPos> allowed = readField(trapPlacer, "allowed", Predicate.class);
            assertFalse(allowed.test(null));
            assertFalse(allowed.test(new BlockPos(1, 64, 1)));
            trapPlacer.disable();
        } finally {
            autoWeb.toggleBind().detach();
            autoTrap.toggleBind().detach();
        }
    }

    @Test
    void placeBlockActionRespectsSameTickMultiActionsGuard() throws Exception {
        assertFalse(PacketWindow.INSTANCE.actionAllowed(InventoryActionKind.BLOCK_INTERACT),
                "Without an active player PacketWindow must fail closed for BLOCK_INTERACT");

        BlockPos floor = new BlockPos(0, 63, 0);
        Vec3 hitPoint = new Vec3(0.5, 64.0, 0.5);
        ScaffoldPlacementTarget support = new ScaffoldPlacementTarget(
                floor, floor.above(), Direction.UP, hitPoint, 64, null);
        PlacementSlot slot = new PlacementSlot(0, InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        PlacementTarget target = new PlacementTarget(floor.above(), support, slot);
        PlacementConstraints constraints = new PlacementConstraints(
                4.5, 3.0, PlacementRotationMode.NORMAL, MovementCorrection.SILENT,
                true, 1, 0, 0, true, 0);

        PlaceBlockAction action = new PlaceBlockAction(new Object(), List.of(target), constraints, 1);
        Method clickStep = PlaceBlockAction.class.getDeclaredMethod("clickStep");
        clickStep.setAccessible(true);
        clickStep.invoke(action);

        assertEquals(PlaceBlockAction.Outcome.PENDING, action.outcomeOf(floor.above()));
        assertFalse(action.entries().getFirst().isSent());
    }

    @Test
    void grimAcProfileValidatesPlacementChecksAndFlagsInvalidPlacements() {
        BlockPos floor = new BlockPos(0, 63, 2);
        Vec3 hitPoint = new Vec3(0.5, 64.0, 2.5);
        ScaffoldPlacementTarget support = new ScaffoldPlacementTarget(
                floor, floor.above(), Direction.UP, hitPoint, 64, null);
        Vec3 eyes = new Vec3(0.5, 65.62, 0.5);
        Rotation lookAtSupport = Rotation.lookingAt(hitPoint, eyes);

        assertTrue(BlockInteractionPipeline.rayMeetsCube(eyes, lookAtSupport, floor, 4.5));
        assertFalse(BlockInteractionPipeline.rayMeetsCube(eyes, new Rotation(180.0f, 0.0f), floor, 4.5),
                "GrimAC RotationPlace: ray away from support must fail");
        assertTrue(PlacementExecutor.validHit(support, support.toHitResult(), eyes, eyes, 4.5, 4.5));
        assertFalse(PlacementExecutor.validHit(support, support.toHitResult(),
                        new Vec3(0.5, 65.62, -2.5), eyes, 4.5, 4.5),
                "GrimAC Reach: far placement from client eyes must fail");
        assertFalse(PlacementExecutor.validHit(support,
                        new BlockHitResult(hitPoint, Direction.UP, floor, true), eyes, eyes, 4.5, 4.5),
                "Inside-block / invalid placement hit must fail");

        AuditReport validPlacement = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(new Vec3(0.5, 64.0, 0.5), lookAtSupport.yaw(), lookAtSupport.pitch(), true);
            session.advanceTick();
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, support.toHitResult(), 1));
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, lookAtSupport.yaw(), lookAtSupport.pitch());
            session.advanceTick();
        });
        assertTrue(validPlacement.passed(), () -> "Clean Grim placement failed:\n" + validPlacement.summary());

        AuditReport multiActionsAttackAndPlace = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            Vec3 pos = session.state().position();
            session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                    new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));
            session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, support.toHitResult(), 1));
        });
        assertTrue(multiActionsAttackAndPlace.hasViolation(GrimAcProfile.NAME, "MultiActions"),
                multiActionsAttackAndPlace.summary());

        AuditReport multiActionsInventoryOpen = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.state().setInventoryOpen(true);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, support.toHitResult(), 1));
        });
        assertTrue(multiActionsInventoryOpen.hasViolation(GrimAcProfile.NAME, "MultiActions"),
                multiActionsInventoryOpen.summary());

        AuditReport postMovePlace = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(new Vec3(0.5, 64.0, 0.5), lookAtSupport.yaw(), lookAtSupport.pitch(), true);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, support.toHitResult(), 1));
        });
        assertTrue(postMovePlace.hasViolation(GrimAcProfile.NAME, "Post"), postMovePlace.summary());

        AuditReport fabricatedPlace = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            BlockHitResult badFaceHit = new BlockHitResult(new Vec3(0.5, 64.0, 2.5), Direction.NORTH, floor, false);
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, badFaceHit, 1));
        });
        assertTrue(fabricatedPlace.hasViolation(GrimAcProfile.NAME, "FabricatedPlace"), fabricatedPlace.summary());
    }

    @Test
    void strictInteractionsTogglePropagatesToConstraintsAndPlacementFailsSafeOnNullInputs() throws Exception {
        AutoWeb autoWeb = new AutoWeb();
        AutoTrap autoTrap = new AutoTrap();
        try {
            var webStrict = readField(autoWeb, "strictInteractions", combatant.client.config.values.BooleanValue.class);
            var trapStrict = readField(autoTrap, "strictInteractions", combatant.client.config.values.BooleanValue.class);
            assertTrue(webStrict.get());
            assertTrue(trapStrict.get());

            webStrict.set(false);
            trapStrict.set(false);

            PlacementConstraints webConstraints = invokeNoArg(autoWeb, "placementConstraints", PlacementConstraints.class);
            PlacementConstraints trapConstraints = invokeNoArg(autoTrap, "placementConstraints", PlacementConstraints.class);
            assertFalse(webConstraints.strict());
            assertFalse(trapConstraints.strict());
            assertEquals(3.0, webConstraints.wallRange());
            assertEquals(3.0, trapConstraints.wallRange());

            assertEquals(null, CombatPlacement.target(null, 5.0, null));
            assertFalse(CombatPlacement.stillEligible(null, null, 5.0, null));
            assertEquals(BlockPos.ZERO, CombatPlacement.predictedFeet(null, Double.NaN));
            assertFalse(CombatPlacement.isWebCellActiveForTarget(null, null, 1.0, true, new AABB(0, 0, 0, 1, 1, 1)));
            assertFalse(CombatPlacement.isWithinTrapFootprint(null, new BlockPos(0, 64, 0), 0.5));
        } finally {
            autoWeb.toggleBind().detach();
            autoTrap.toggleBind().detach();
        }
    }

    @Test
    void autoTrapSidesWallsFeetAndHeadCellsWithoutARoof() {
        BlockPos feet = new BlockPos(4, 64, -2);
        List<BlockPos> path = CombatPlacement.trap(feet, AutoTrap.TrapMode.SIDES, pos -> pos.y() >= 64);
        assertTrue(path.contains(feet.north()));
        assertTrue(path.contains(feet.east()));
        assertTrue(path.contains(feet.south()));
        assertTrue(path.contains(feet.west()));
        assertTrue(path.contains(feet.north().above()));
        assertTrue(path.contains(feet.west().above()));
        assertFalse(path.contains(feet.above(2)), "SIDES must not add the roof");
        assertFalse(path.contains(feet), "never place inside the target's feet");
        assertFalse(path.contains(feet.above()), "never place inside the target's head");
    }

    @Test
    void higherPriorityPlacerClaimsSharedCellsAndReleasesThemOnDisable() throws Exception {
        AutoWeb owner = new AutoWeb();
        BlockPlacer lower = new BlockPlacer(owner, ActionPriority.COMBAT + 1,
                pos -> null,
                () -> new PlacementConstraints(4.5, 3.0, PlacementRotationMode.NORMAL,
                        MovementCorrection.SILENT, true, 1, 0, 0, true, 0, true),
                () -> 0, () -> 0, () -> 1, () -> false, () -> false);
        BlockPlacer higher = new BlockPlacer(owner, ActionPriority.COMBAT + 2,
                pos -> null,
                () -> new PlacementConstraints(4.5, 3.0, PlacementRotationMode.NORMAL,
                        MovementCorrection.SILENT, true, 1, 0, 0, true, 0, true),
                () -> 0, () -> 0, () -> 1, () -> false, () -> false);
        try {
            lower.enable();
            higher.enable();
            Method claimed = BlockPlacer.class.getDeclaredMethod("claimedByHigherPriority", BlockPos.class);
            claimed.setAccessible(true);
            BlockPos cell = new BlockPos(3, 64, -1);
            lower.update(List.of(cell));
            higher.update(List.of(cell));
            assertTrue((Boolean) claimed.invoke(lower, cell),
                    "lower-priority AutoTrap must leave a cell higher-priority AutoWeb wants alone");
            assertFalse((Boolean) claimed.invoke(higher, cell),
                    "higher-priority placement is never blocked by a lower-priority claim");
            higher.update(List.of());
            assertFalse((Boolean) claimed.invoke(lower, cell),
                    "an empty higher-priority queue releases the claim");
            higher.update(List.of(cell));
            assertTrue((Boolean) claimed.invoke(lower, cell));
            higher.disable();
            assertFalse((Boolean) claimed.invoke(lower, cell),
                    "disabling the higher-priority module releases its claims");
            assertFalse((Boolean) claimed.invoke(lower, new BlockPos(4, 64, -1)));
        } finally {
            lower.disable();
            higher.disable();
            owner.toggleBind().detach();
        }
    }

    private static <T> T readField(Object target, String name, Class<T> type) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(target));
    }

    private static <T> T invokeNoArg(Object target, String name, Class<T> type) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return type.cast(method.invoke(target));
    }
}
