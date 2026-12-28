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
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.PacketEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.player.inventory.InventorySwap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.SharedConstants;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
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

final class PearlCatchGrimTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("PearlCatchGrimTest setup");
        RotationManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
    }

    @Test
    void unrelatedRotationOwnerGuardBlocksStartOnlyWhenAnotherOwnerHoldsRotation() throws Exception {
        PearlCatch module = new PearlCatch();
        try {
            module.setEnabled(true);
            Method hasUnrelated = PearlCatch.class.getDeclaredMethod("hasUnrelatedRotationOwner");
            hasUnrelated.setAccessible(true);

            // Clean RotationManager -> no unrelated owner
            assertFalse((Boolean) hasUnrelated.invoke(module));

            // Different owner holding active rotation -> unrelated owner detected
            Object otherModule = new Object();
            RotationManager.INSTANCE.setRotationTarget(
                    new RotationTarget(new Rotation(90.0f, 15.0f), null, List.of(),
                            2, 4.0f, false, MovementCorrection.SILENT, null),
                    80, otherModule);
            updateRotationManager(new Rotation(0.0f, 0.0f, true));
            assertTrue((Boolean) hasUnrelated.invoke(module));

            // PearlCatch itself owning higher-priority rotation -> allowed
            RotationManager.INSTANCE.setRotationTarget(
                    new RotationTarget(new Rotation(0.0f, 90.0f), null, List.of(),
                            2, 4.0f, false, MovementCorrection.SILENT, null),
                    90, module);
            updateRotationManager(new Rotation(0.0f, 0.0f, true));
            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));
            assertFalse((Boolean) hasUnrelated.invoke(module));

            module.onDisable();
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void startingAndAimingStagesRespectBoundedTimeoutsAndResetCleanly() throws Exception {
        PearlCatch module = new PearlCatch();
        try {
            BooleanValue follow = findConfigValue(module, "pearlCatchFollow", BooleanValue.class);
            follow.set(false);
            assertFalse(module.isFollowing());
            assertEquals(PearlCatch.Stage.IDLE, module.stage());
            assertFalse(module.hasPendingTrigger());
            assertEquals(0, module.startTicks());
            assertEquals(0, module.aimTicks());
            assertNull(module.candidate());

            Field stageField = PearlCatch.class.getDeclaredField("stage");
            stageField.setAccessible(true);
            Field startTicksField = PearlCatch.class.getDeclaredField("startTicks");
            startTicksField.setAccessible(true);

            stageField.set(module, PearlCatch.Stage.STARTING);
            startTicksField.setInt(module, 12);
            Method resetMethod = PearlCatch.class.getDeclaredMethod("reset");
            resetMethod.setAccessible(true);
            resetMethod.invoke(module);
            assertEquals(PearlCatch.Stage.IDLE, module.stage());
            assertEquals(0, module.startTicks());
            assertEquals(0, module.aimTicks());
            assertNull(module.candidate());
        } finally {
            detachModule(module);
        }
    }

    @Test
    void heldItemRoutingAndUseFailClosedWithoutPlayer() throws Exception {
        PearlCatch module = new PearlCatch();
        try {
            AtomicBoolean handActionRan = new AtomicBoolean(false);
            assertFalse(InventorySwap.INSTANCE.withHeldItem(InteractionHand.OFF_HAND, () -> handActionRan.set(true)));
            assertFalse(InventorySwap.INSTANCE.withHeldItem(InteractionHand.MAIN_HAND, () -> handActionRan.set(true)));
            assertFalse(handActionRan.get(), "withHeldItem must fail closed when no player/window is active");

            Method useMethod = PearlCatch.class.getDeclaredMethod("use", net.minecraft.world.item.Item.class);
            useMethod.setAccessible(true);
            assertFalse((Boolean) useMethod.invoke(module, Items.ENDER_PEARL));
            assertFalse((Boolean) useMethod.invoke(module, Items.WIND_CHARGE));
        } finally {
            detachModule(module);
        }
    }

    @Test
    void pearlAndWindChargeComboWithMovementLockRetryPassesGrimAcBadPacketsJAndPost() {
        PearlCatch module = new PearlCatch();
        try {
            module.setEnabled(true);
            RotationManager manager = RotationManager.INSTANCE;

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                // Tick 0 (STARTING blocked by movement lock): player stops moving so next tick allows inventory swap
                session.sendPacket(new ServerboundPlayerInputPacket(
                        new Input(true, false, false, false, false, false, false)));
                session.stepVanillaMovement(1.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();

                // Tick 1: movement lock brings player stationary -> 1-click inventory SWAP -> PRE_MOVE pearl throw -> swap back + close
                session.sendPacket(new ServerboundPlayerInputPacket(
                        new Input(false, false, false, false, false, false, false)));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();

                session.sendPacket(new ServerboundContainerClickPacket(
                        0, 1, (short) 12, (byte) 0, ContainerInput.SWAP,
                        Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
                session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0.0f, 0.0f));
                session.sendPacket(new ServerboundContainerClickPacket(
                        0, 2, (short) 12, (byte) 0, ContainerInput.SWAP,
                        Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
                session.sendPacket(new ServerboundContainerClosePacket(0));
                session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                session.advanceTick();

                // Tick 3-4 (WAITING windDelay=2)
                for (int i = 0; i < 2; i++) {
                    session.stepVanillaMovement(0.0f, 0.0f, false, false, false, 0.0f, 0.0f);
                    session.advanceTick();
                }

                // Tick 5 (AIMING): silent downward rotation (pitch=90) -> PRE_MOVE wind charge -> matching MOVE packet
                manager.setRotationTarget(
                        new RotationTarget(new Rotation(0.0f, 90.0f), null, List.of(),
                                2, 4.0f, false, MovementCorrection.SILENT, null),
                        55, module);
                try {
                    updateRotationManager(new Rotation(0.0f, 0.0f, true));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                assertTrue(manager.ownsActiveRotation(module));

                EventSync sync = new EventSync(0.0f, 0.0f);
                manager.onSync(sync);
                float yaw = manager.resolvePacketYaw(sync.getYaw());
                float pitch = manager.resolvePacketPitch();
                assertEquals(90.0f, pitch, 1.0e-4f);

                session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 2, yaw, pitch));
                ServerboundMovePlayerPacket.PosRot move = new ServerboundMovePlayerPacket.PosRot(
                        session.state().position().x,
                        session.state().position().y,
                        session.state().position().z,
                        yaw, pitch, true, false);
                session.sendPacket(move);
                manager.onPacketSend(new PacketEvent.Send(move));
                session.advanceTick();
            });

            assertTrue(report.passed(), () -> "PearlCatch combo violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }

        // Negative controls: GrimAC catches BadPacketsJ pitch mismatch and Post-move item use
        AuditReport mismatch = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0.0f, 0.0f));
            session.sendMove(Vec3.ZERO, 0.0f, 90.0f, true);
        });
        assertTrue(mismatch.hasViolation(GrimAcProfile.NAME, "BadPacketsJ"), mismatch.summary());

        AuditReport post = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(Vec3.ZERO, 0.0f, 90.0f, true);
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0.0f, 90.0f));
        });
        assertTrue(post.hasViolation(GrimAcProfile.NAME, "Post"), post.summary());
    }

    private static void updateRotationManager(Rotation playerRotation) throws Exception {
        Method update = RotationManager.class.getDeclaredMethod("update", Rotation.class);
        update.setAccessible(true);
        update.invoke(RotationManager.INSTANCE, playerRotation);
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(PearlCatch module, String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }

    private static void detachModule(PearlCatch module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
