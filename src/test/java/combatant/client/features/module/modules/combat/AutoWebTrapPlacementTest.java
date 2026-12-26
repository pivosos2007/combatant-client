/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.automation.ActionCoordinator;
import combatant.client.automation.ActionLease;
import combatant.client.automation.ActionPriority;
import combatant.client.automation.ActionResource;
import combatant.client.automation.ActionScheduler;
import combatant.client.automation.AutomationTask;
import combatant.client.automation.actions.PlaceBlockAction;
import combatant.client.automation.placement.PlacementConstraints;
import combatant.client.automation.placement.PlacementExecutor;
import combatant.client.automation.placement.PlacementRotationMode;
import combatant.client.automation.placement.PlacementSlot;
import combatant.client.automation.placement.PlacementTarget;
import combatant.client.runtime.ClientRuntime;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.placer.BlockPlacer;
import combatant.client.util.block.scaffold.ScaffoldPlacementTarget;
import combatant.client.util.player.inventory.InventoryActionKind;
import combatant.client.util.player.inventory.PacketWindow;
import combatant.client.util.player.inventory.PacketWindowTestSupport;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutoWebTrapPlacementTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("AutoWebTrapPlacementTest setup");
        RotationManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
    }

    @Test
    void autoWebAndAutoTrapOutrankKillAuraAndAutoCrystalInRotationAndResourceArbitration() throws Exception {
        AutoWeb autoWeb = new AutoWeb();
        AutoTrap autoTrap = new AutoTrap();
        try {
            // Headless modules disable themselves without a world. Exercise the real
            // placer priorities with independent, always-active request owners.
            Object webOwner = new Object();
            Object trapOwner = new Object();
            Object auraOwner = new Object();
            Object crystalOwner = new Object();
            BlockPlacer webPlacer = readField(autoWeb, "blockPlacer", BlockPlacer.class);
            BlockPlacer trapPlacer = readField(autoTrap, "blockPlacer", BlockPlacer.class);
            int webPriority = readField(webPlacer, "priority", Integer.class);
            int trapPriority = readField(trapPlacer, "priority", Integer.class);

            Method update = RotationManager.class.getDeclaredMethod("update", Rotation.class);
            update.setAccessible(true);

            // KillAura (10) and AutoCrystal (35) already hold active rotation requests.
            RotationTarget auraTarget = new RotationTarget(
                    new Rotation(10.0f, 0.0f, false), null, null, List.of(), 2, 1.0f, false, MovementCorrection.SILENT, null);
            RotationTarget crystalTarget = new RotationTarget(
                    new Rotation(20.0f, 0.0f, false), null, null, List.of(), 2, 1.0f, false, MovementCorrection.SILENT, null);
            RotationTarget trapTarget = new RotationTarget(
                    new Rotation(45.0f, 20.0f, false), null, null, List.of(), 2, 1.0f, false, MovementCorrection.SILENT, null);
            RotationTarget webTarget = new RotationTarget(
                    new Rotation(-90.0f, 45.0f, false), null, null, List.of(), 2, 1.0f, false, MovementCorrection.SILENT, null);

            RotationManager.INSTANCE.setRotationTarget(auraTarget, 10, auraOwner);
            RotationManager.INSTANCE.setRotationTarget(crystalTarget, 35, crystalOwner);
            RotationManager.INSTANCE.setRotationTarget(trapTarget, trapPriority, trapOwner);
            update.invoke(RotationManager.INSTANCE, Rotation.ZERO);

            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(trapOwner),
                    "AutoTrap must preempt KillAura and AutoCrystal when placing");
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(auraOwner));
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(crystalOwner));

            RotationManager.INSTANCE.setRotationTarget(trapTarget, trapPriority, trapOwner);
            RotationManager.INSTANCE.setRotationTarget(webTarget, webPriority, webOwner);
            update.invoke(RotationManager.INSTANCE, Rotation.ZERO);

            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(webOwner),
                    "AutoWeb must preempt AutoTrap, AutoCrystal, and KillAura");

            // Once AutoWeb releases, a still-pending AutoTrap can resume.
            RotationManager.INSTANCE.release(webOwner, false);
            RotationManager.INSTANCE.clear(webOwner);
            // Renew all competing requests so ownership is checked against live contenders.
            RotationManager.INSTANCE.setRotationTarget(auraTarget, 10, auraOwner);
            RotationManager.INSTANCE.setRotationTarget(crystalTarget, 35, crystalOwner);
            RotationManager.INSTANCE.setRotationTarget(trapTarget, trapPriority, trapOwner);
            update.invoke(RotationManager.INSTANCE, Rotation.ZERO);
            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(trapOwner));

            // Verify ActionCoordinator resource arbitration matches.
            ActionCoordinator coordinator = new ActionCoordinator();
            ActionScheduler scheduler = new ActionScheduler(coordinator);
            AtomicBoolean killAuraRevoked = new AtomicBoolean();
            var lowHolder = new combatant.client.automation.LeaseHolder() {
                @Override
                public void onLeaseRevoked(ActionLease lease, ActionLease.RevokeReason reason) {
                    killAuraRevoked.set(true);
                }
            };
            assertTrue(coordinator.tryAcquire(lowHolder, 10, AutomationTask.DEFAULT_MANUAL_YIELD, 1L,
                    ActionResource.INTERACTION, ActionResource.HOTBAR, ActionResource.ROTATION));
            combatant.client.automation.LeaseHolder highHolder = (lease, reason) -> {};
            assertTrue(coordinator.tryAcquire(highHolder, webPriority, AutomationTask.DEFAULT_MANUAL_YIELD, 1L,
                    ActionResource.INTERACTION, ActionResource.HOTBAR, ActionResource.ROTATION));
            assertTrue(killAuraRevoked.get());
            assertEquals(highHolder, coordinator.holder(ActionResource.ROTATION));
            scheduler.cancelAll("done");
        } finally {
            autoWeb.setEnabled(false);
            autoTrap.setEnabled(false);
            autoWeb.toggleBind().detach();
            autoTrap.toggleBind().detach();
        }
    }

    @Test
    void blockPlacerClearsStaleTaskImmediatelyWhenUnsentTargetsAreDropped() throws Exception {
        AutoWeb autoWeb = new AutoWeb();
        try {
            BlockPlacer placer = new BlockPlacer(
                    autoWeb, ActionPriority.COMBAT + 2,
                    pos -> null,
                    () -> new PlacementConstraints(4.5, 3.0, PlacementRotationMode.NORMAL,
                            MovementCorrection.SILENT, true, 1, 0, 0, true, 0, true),
                    () -> 0, () -> 0, () -> 1, () -> false, () -> false);

            BlockPos cell = new BlockPos(2, 64, 2);
            ScaffoldPlacementTarget support = new ScaffoldPlacementTarget(
                    cell.below(), cell, Direction.UP, new Vec3(2.5, 64.0, 2.5), 64.0, Rotation.ZERO);
            PlacementSlot slot = new PlacementSlot(0, InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            PlaceBlockAction action = new PlaceBlockAction(
                    placer, List.of(new PlacementTarget(cell, support, slot)),
                    new PlacementConstraints(4.5, 3.0, PlacementRotationMode.NORMAL,
                            MovementCorrection.SILENT, true, 1, 0, 0, true, 0, true), 1);

            ActionCoordinator coordinator = new ActionCoordinator();
            ActionScheduler scheduler = new ActionScheduler(coordinator);
            AutomationTask task = AutomationTask.builder(autoWeb, "BlockPlacer:AutoWeb", action)
                    .priority(ActionPriority.COMBAT + 2)
                    .build();
            scheduler.submit(task);

            setField(placer, "enabled", true);
            setField(placer, "activeTask", task);
            setField(placer, "activeAction", action);

            placer.update(List.of(cell));
            assertEquals(cell, placer.getCurrentPlacementPos());

            // Target moves out of cell before click is sent -> task cancelled immediately, no stale reservation.
            placer.clear();
            assertNull(placer.getCurrentPlacementPos());
            assertTrue(task.isDone());
            assertTrue(placer.isDone());
        } finally {
            autoWeb.toggleBind().detach();
        }
    }

    @Test
    void packetWindowSlotAndInteractOrderingMatchesGrimAcPlacementSequence() {
        PacketWindow window = PacketWindow.INSTANCE;
        try {
            Method reset = PacketWindow.class.getDeclaredMethod("reset");
            Method tickStart = PacketWindow.class.getDeclaredMethod("noteTickStart");
            Method noteUseItemOn = PacketWindow.class.getDeclaredMethod("noteUseItemOn");
            Method noteMovement = PacketWindow.class.getDeclaredMethod("noteMovement", long.class);
            reset.setAccessible(true);
            tickStart.setAccessible(true);
            noteUseItemOn.setAccessible(true);
            noteMovement.setAccessible(true);

            reset.invoke(window);
            tickStart.invoke(window);
            assertTrue(window.slotChangeAllowed(), "Pre-movement tick start must allow hotbar slot switch");

            // After block interaction or movement, slot changes wait until next tick start + 30ms gap.
            noteUseItemOn.invoke(window);
            assertFalse(window.slotChangeAllowed());
            noteMovement.invoke(window, 1_000_000_000L);
            assertFalse(window.slotChangeAllowed());
            tickStart.invoke(window);
            assertTrue(PacketWindowTestSupport.actionAllowed(InventoryActionKind.BLOCK_INTERACT, false));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        // Verify GrimAcProfile accepts clean pre-tick slot change -> rotation move -> useItemOn -> swing.
        BlockPos floor = new BlockPos(0, 63, 2);
        Vec3 hitPoint = new Vec3(0.5, 64.0, 2.5);
        ScaffoldPlacementTarget support = new ScaffoldPlacementTarget(
                floor, floor.above(), Direction.UP, hitPoint, 64.0, null);
        Vec3 eyes = new Vec3(0.5, 65.62, 0.5);
        Rotation look = Rotation.lookingAt(hitPoint, eyes);

        assertTrue(BlockInteractionPipeline.rayMeetsCube(eyes, look, floor, 4.5));
        assertTrue(PlacementExecutor.validHit(support, support.toHitResult(), eyes, eyes, 4.5, 4.5));

        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendPacket(new ServerboundSetCarriedItemPacket(2));
            session.sendMove(new Vec3(0.5, 64.0, 0.5), look.yaw(), look.pitch(), true);
            session.advanceTick();
            session.sendPacket(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, support.toHitResult(), 1));
            session.sendPacket(ServerboundPunchPacket.INSTANCE);
            session.stepVanillaMovement(0.0f, 0.0f, false, false, false, look.yaw(), look.pitch());
            session.advanceTick();
        });
        assertTrue(report.passed(), () -> "Grim placement sequence failed:\n" + report.summary());
    }

    private static <T> T readField(Object target, String name, Class<T> type) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(target));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
