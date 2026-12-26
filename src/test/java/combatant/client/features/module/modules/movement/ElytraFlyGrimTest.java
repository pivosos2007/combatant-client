/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.HeadlessSession;
import combatant.client.anticheat.VanillaPhysicsStepper;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.events.EventBus;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.ElytraTravelEvent;
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.PlayerMoveEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.player.ElytraFlightPhysics;
import combatant.client.util.player.ElytraRecastUtil;
import combatant.client.util.player.inventory.PacketWindow;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ElytraFlyGrimTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ElytraFlyGrimTest setup");
        RotationManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimIsFirstClassModeWithDistinctIdentityAndControlSettings() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            BooleanValue aimFirework = findConfigValue(module, "elytrafly_firework_silent_rotation", BooleanValue.class);
            BooleanValue considerInventory = findConfigValue(module, "elytrafly_firework_consider_inventory", BooleanValue.class);
            BooleanValue holdAltitude = findConfigValue(module, "elytrafly_control_hold_altitude", BooleanValue.class);
            BooleanValue autoFirework = findConfigValue(module, "elytrafly_control_auto_firework", BooleanValue.class);

            assertNotEquals(ElytraFly.Mode.CONTROL, ElytraFly.Mode.GRIM);
            assertTrue(mode.setById("grim").isApplied());
            assertEquals(ElytraFly.Mode.GRIM, mode.get());
            assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(mode.get()));
            assertTrue(considerInventory.isVisible());
            assertTrue(holdAltitude.isVisible());
            assertTrue(autoFirework.isVisible());

            assertTrue(mode.setById("control").isApplied());
            assertEquals(ElytraFly.Mode.CONTROL, mode.get());
            assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(mode.get()));
            assertTrue(considerInventory.isVisible());
            assertTrue(holdAltitude.isVisible());
            assertTrue(autoFirework.isVisible());

            mode.set(ElytraFly.Mode.FIREWORK);
            assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraFly.recastModeFor(mode.get()));
            aimFirework.set(true);
            assertTrue(aimFirework.get());
            assertTrue(considerInventory.isVisible());
        } finally {
            detachModule(module);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void packetModeSettingsAreVisibleAndMetadataFilterOnlyCancelsFallFlyingResets() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            BooleanValue packetAutoStart = findConfigValue(module, "elytrafly_packet_auto_start", BooleanValue.class);
            EnumValue<ElytraFly.PacketSubMode> packetSubMode =
                    findConfigValue(module, "elytrafly_packet_sub_mode", EnumValue.class);
            BooleanValue packetCancelCorrections =
                    findConfigValue(module, "elytrafly_packet_cancel_corrections", BooleanValue.class);

            mode.set(ElytraFly.Mode.PACKET);
            assertTrue(packetAutoStart.isVisible());
            assertTrue(packetSubMode.isVisible());
            assertTrue(packetCancelCorrections.isVisible());
            assertEquals(ElytraFly.PacketSubMode.NORMAL, packetSubMode.get());
            assertFalse(packetCancelCorrections.get());

            assertTrue(ElytraFly.isFallFlyingResetPacket(List.of(
                    new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, (byte) 0x00)
            )));
            assertTrue(ElytraFly.isFallFlyingResetPacket(List.of(
                    new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, (byte) 0x08),
                    new SynchedEntityData.DataValue<>(6, EntityDataSerializers.POSE, Pose.STANDING)
            )));
            assertFalse(ElytraFly.isFallFlyingResetPacket(List.of(
                    new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, (byte) 0x80)
            )));
            assertFalse(ElytraFly.isFallFlyingResetPacket(List.of(
                    new SynchedEntityData.DataValue<>(9, EntityDataSerializers.FLOAT, 18.0f)
            )));
            assertFalse(ElytraFly.isFallFlyingResetPacket(List.of(
                    new SynchedEntityData.DataValue<>(0, EntityDataSerializers.BYTE, (byte) 0x00),
                    new SynchedEntityData.DataValue<>(9, EntityDataSerializers.FLOAT, 18.0f)
            )));
        } finally {
            detachModule(module);
        }
    }

    @Test
    void wornOrMissingGlidersCannotStartFlight() {
        assertFalse(ElytraRecastUtil.isElytraUsable(null));
        assertFalse(ElytraRecastUtil.isElytraUsable(net.minecraft.world.item.ItemStack.EMPTY));
        var wings = new net.minecraft.world.item.ItemStack(net.minecraft.core.Holder.direct(
                net.minecraft.world.item.Items.ELYTRA,
                net.minecraft.core.component.DataComponentMap.builder()
                        .set(net.minecraft.core.component.DataComponents.GLIDER, net.minecraft.util.Unit.INSTANCE)
                        .set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, 432)
                        .build()));
        wings.setDamageValue(wings.getMaxDamage() - 2);
        assertTrue(ElytraRecastUtil.isElytraUsable(wings));
        wings.setDamageValue(wings.getMaxDamage() - 1);
        assertFalse(ElytraRecastUtil.isElytraUsable(wings));
    }

    @Test
    void noSingleplayerServerHardGateExistsInElytraFly() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/combatant/client/features/module/modules/movement/ElytraFly.java"));
        assertFalse(source.contains("hasSingleplayerServer"),
                "ElytraFly must operate identically in singleplayer and multiplayer");
    }

    @Test
    void packetWindowSlotBlockAfterStateChangeClearsOnNextTickStart() throws Exception {
        Method onGameTick = PacketWindow.class.getDeclaredMethod("onGameTick", GameTickEvent.class);
        onGameTick.setAccessible(true);
        Method onPacketSend = PacketWindow.class.getDeclaredMethod("onPacketSend", PacketEvent.Send.class);
        onPacketSend.setAccessible(true);
        Method reset = PacketWindow.class.getDeclaredMethod("reset");
        reset.setAccessible(true);

        try {
            reset.invoke(PacketWindow.INSTANCE);
            onGameTick.invoke(PacketWindow.INSTANCE, new GameTickEvent());
            assertTrue(PacketWindow.INSTANCE.slotChangeAllowed());
            assertTrue(ElytraFly.fireworkWindowOpen(ElytraFly.Mode.GRIM));

            // Simulate aiStep() sending START_SPRINTING before EventSync.
            onPacketSend.invoke(PacketWindow.INSTANCE, new PacketEvent.Send(
                    HeadlessSession.playerCommand(1, ServerboundPlayerCommandPacket.Action.START_SPRINTING)));
            assertFalse(PacketWindow.INSTANCE.slotChangeAllowed(),
                    "State command in tick window must block same-tick slot change (PacketOrderE)");

            assertFalse(ElytraFly.fireworkWindowOpen(ElytraFly.Mode.GRIM));
            assertTrue(ElytraFly.fireworkWindowOpen(ElytraFly.Mode.CONTROL));

            // Movement packet closes the window, and next GameTickEvent opens a clean pre-action window.
            onPacketSend.invoke(PacketWindow.INSTANCE, new PacketEvent.Send(
                    new ServerboundMovePlayerPacket.StatusOnly(false, false)));
            assertFalse(PacketWindow.INSTANCE.slotChangeAllowed());
            assertFalse(ElytraFly.fireworkWindowOpen(ElytraFly.Mode.GRIM));
            onGameTick.invoke(PacketWindow.INSTANCE, new GameTickEvent());
            assertFalse(PacketWindow.INSTANCE.isPostMovement());
        } finally {
            reset.invoke(PacketWindow.INSTANCE);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void disableModeChangeAndWorldChangeClearOrReleaseRotationOwnership() throws Exception {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            for (ElytraFly.Mode testMode : List.of(ElytraFly.Mode.CONTROL, ElytraFly.Mode.GRIM)) {
                mode.set(testMode);
                module.setEnabled(true);

                Method queueSilentRotation = ElytraFly.class.getDeclaredMethod(
                        "queueSilentRotation", float.class, float.class, int.class, int.class);
                queueSilentRotation.setAccessible(true);

                queueSilentRotation.invoke(module, 45.0f, -12.0f, 65, 2);
                updateRotationManager(new Rotation(0.0f, 0.0f, true));
                assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));
                RotationTarget active = RotationManager.INSTANCE.getActiveRotationTarget();
                assertNotNull(active);
                assertEquals(MovementCorrection.SILENT, active.movementCorrection);

                // onDisable() clears rotation ownership immediately
                module.onDisable();
                assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));

                // Re-acquire, then switch mode -> syncModeChange() releases ownership
                module.onEnable();
                queueSilentRotation.invoke(module, 90.0f, -5.0f, 65, 2);
                updateRotationManager(new Rotation(0.0f, 0.0f, true));
                assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));

                mode.set(ElytraFly.Mode.FIREWORK);
                Method syncModeChange = ElytraFly.class.getDeclaredMethod("syncModeChange");
                syncModeChange.setAccessible(true);
                syncModeChange.invoke(module);
                assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));

                // Re-acquire, then WorldChangeEvent clears ownership
                queueSilentRotation.invoke(module, 120.0f, 0.0f, 65, 2);
                updateRotationManager(new Rotation(0.0f, 0.0f, true));
                assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));

                Method onWorldChange = ElytraFly.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
                onWorldChange.setAccessible(true);
                onWorldChange.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
                assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));

                module.setEnabled(false);
            }
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void eventSyncFireworkNeverSchedulesPostMoveActionAndChecksOwnership() throws Exception {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            Field queuedField = ElytraFly.class.getDeclaredField("queuedFireworkMode");
            queuedField.setAccessible(true);
            Method onSyncFirework = ElytraFly.class.getDeclaredMethod("onSyncFirework", EventSync.class);
            onSyncFirework.setAccessible(true);

            for (ElytraFly.Mode testMode : List.of(ElytraFly.Mode.CONTROL, ElytraFly.Mode.GRIM, ElytraFly.Mode.FIREWORK)) {
                mode.set(testMode);
                module.setEnabled(true);
                queuedField.set(module, testMode);

                EventSync syncEvent = new EventSync(0.0f, 0.0f);
                RotationManager.INSTANCE.setRotationTarget(
                        new RotationTarget(new Rotation(45.0f, -15.0f), null, List.of(),
                                2, 0.5f, false, MovementCorrection.SILENT, null),
                        65, module);
                updateRotationManager(new Rotation(0.0f, 0.0f, true));
                RotationManager.INSTANCE.onSync(syncEvent);
                assertTrue(syncEvent.isSilentRotation());
                assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));

                onSyncFirework.invoke(module, syncEvent);
                assertNull(syncEvent.getPostAction(),
                        "Firework launch must run in EventSync HEAD (PRE_MOVE), never via addPostAction (POST_MOVE)");
                assertNull(queuedField.get(module));
                module.setEnabled(false);
            }
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void silentControlAndAimFireworkPassGrimAcPostAndBadPacketsJChecks() throws Exception {
        ElytraFly module = new ElytraFly();
        try {
            module.setEnabled(true);
            RotationManager manager = RotationManager.INSTANCE;

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                float cameraYaw = 0.0f;
                float cameraPitch = 0.0f;
                for (int tick = 0; tick < 10; tick++) {
                    float targetYaw = 15.0f + tick * 6.0f;
                    float targetPitch = -10.0f;

                    manager.setRotationTarget(
                            new RotationTarget(new Rotation(targetYaw, targetPitch), null, List.of(),
                                    2, 0.5f, false, MovementCorrection.SILENT, null),
                            65, module);
                    try {
                        updateRotationManager(new Rotation(cameraYaw, cameraPitch, true));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    assertTrue(manager.ownsActiveRotation(module));

                    EventSync syncEvent = new EventSync(cameraYaw, cameraPitch);
                    manager.onSync(syncEvent);
                    float packetYaw = manager.resolvePacketYaw(syncEvent.getYaw());
                    float packetPitch = manager.resolvePacketPitch();

                    if (tick == 3 || tick == 8) {
                        // Launch firework at EventSync HEAD (PRE_MOVE) with exact silent rotation
                        session.sendPacket(new ServerboundUseItemPacket(
                                InteractionHand.MAIN_HAND, tick + 1, packetYaw, packetPitch));
                    }

                    ServerboundMovePlayerPacket.PosRot move = new ServerboundMovePlayerPacket.PosRot(
                            0.0, 70.0 + tick * 0.1, tick * 0.5, packetYaw, packetPitch, false, false);
                    session.sendPacket(move);
                    manager.onPacketSend(new PacketEvent.Send(move));
                    session.advanceTick();
                }
            });

            assertTrue(report.passed(), () -> "Grim ElytraFly silent rotation + firework violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }

        // Negative controls: POST_MOVE launch triggers Post; mismatched rotation triggers BadPacketsJ.
        AuditReport postMoveReport = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendMove(new Vec3(0.0, 70.0, 0.0), 30.0f, -10.0f, false);
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 30.0f, -10.0f));
        });
        assertTrue(postMoveReport.hasViolation(GrimAcProfile.NAME, "Post"), postMoveReport.summary());

        AuditReport badPacketsJReport = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendPacket(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, 0.0f, 0.0f));
            session.sendMove(new Vec3(0.0, 70.0, 0.0), 45.0f, -12.0f, false);
        });
        assertTrue(badPacketsJReport.hasViolation(GrimAcProfile.NAME, "BadPacketsJ"), badPacketsJReport.summary());
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimPhaseGlideSustainsFlightWithoutFireworksAndPassesGrimAc() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);

            ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
            RotationManager manager = RotationManager.INSTANCE;
            final double[] finalY = new double[1];
            final double[] minY = new double[1];
            final double[] maxY = new double[1];
            final double[] totalHorizontalDist = new double[1];
            final boolean[] sawDive = new boolean[1];
            final double[] finalHorizontalSpeed = new double[1];

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                double holdY = 120.0;
                Vec3 pos = new Vec3(0.0, holdY, 0.0);
                Vec3 vel = new Vec3(0.0, -0.08, 0.90);
                Rotation currentRot = new Rotation(0.0f, 0.0f, true);
                double lowest = pos.y;
                double highest = pos.y;
                double distance = 0.0;

                for (int tick = 0; tick < 400; tick++) {
                    float desiredPitch = ElytraFly.computeGrimTargetPitch(
                            glideState,
                            vel.horizontalDistance(),
                            pos.y - holdY,
                            true,
                            false,
                            false,
                            40.0f,
                            35.0f,
                            30.0 / 20.0,
                            18.0 / 20.0
                    );
                    if (glideState.phase == ElytraFly.GrimGlidePhase.DIVE) sawDive[0] = true;

                    currentRot = ElytraFly.stepSilentRotation(currentRot, 0.0f, desiredPitch, 12.0f);
                    manager.setRotationTarget(
                            new RotationTarget(currentRot, null, List.of(),
                                    2, 0.5f, false, MovementCorrection.SILENT, null),
                            8, module);
                    try {
                        updateRotationManager(new Rotation(0.0f, 0.0f, true));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    assertTrue(manager.ownsActiveRotation(module));

                    EventSync syncEvent = new EventSync(0.0f, 0.0f);
                    manager.onSync(syncEvent);
                    float packetYaw = manager.resolvePacketYaw(syncEvent.getYaw());
                    float packetPitch = manager.resolvePacketPitch();
                    assertEquals(0.0f, packetYaw, 1.0E-4f);
                    assertTrue(Math.abs(packetPitch) <= 90.0f);

                    currentRot = new Rotation(packetYaw, packetPitch, true);
                    vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                    pos = pos.add(vel);
                    distance += vel.horizontalDistance();
                    lowest = Math.min(lowest, pos.y);
                    highest = Math.max(highest, pos.y);

                    ServerboundMovePlayerPacket.PosRot move = new ServerboundMovePlayerPacket.PosRot(
                            pos.x, pos.y, pos.z, packetYaw, packetPitch, false, false);
                    session.sendPacket(move);
                    manager.onPacketSend(new PacketEvent.Send(move));
                    session.advanceTick();
                }
                finalY[0] = pos.y;
                minY[0] = lowest;
                maxY[0] = highest;
                finalHorizontalSpeed[0] = vel.horizontalDistance();
                totalHorizontalDist[0] = distance;
            });

            assertTrue(sawDive[0], "GRIM glide must dive to accelerate from a slow entry speed");
            double avgHorizontal = totalHorizontalDist[0] / 400.0;
            assertTrue(avgHorizontal > 1.35,
                    () -> "No-firework GRIM glide must sustain >27 b/s (1.35 b/t), avg=" + avgHorizontal);
            assertTrue(finalHorizontalSpeed[0] >= 1.40,
                    () -> "No-firework GRIM glide must finish at cruise speed, speed=" + finalHorizontalSpeed[0]);
            // Without rockets a real elytra glide trades height for speed (~0.17 b/t descent at 30 b/s).
            assertTrue(finalY[0] >= 45.0,
                    () -> "No-firework GRIM glide must descend gently, finalY=" + finalY[0]);
            assertTrue(minY[0] >= 45.0, () -> "GRIM glide must bound altitude loss, minY=" + minY[0]);
            assertTrue(maxY[0] <= 121.0, () -> "GRIM glide must not balloon upward, maxY=" + maxY[0]);
            assertTrue(report.passed(), () -> "GRIM glide phase controller violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimRocketCruiseAcceleratesAndHoldsAltitudeWithGrimAcCompliance() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);

            ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
            RotationManager manager = RotationManager.INSTANCE;
            final double[] finalY = new double[1];
            final double[] minY = new double[1];
            final double[] maxY = new double[1];
            final double[] totalHorizontalDist = new double[1];
            final int[] rocketLaunches = new int[1];
            final int[] firstFastTick = {-1};

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                double holdY = 121.0;
                Vec3 pos = new Vec3(0.0, 120.0, 0.0);
                Vec3 vel = new Vec3(0.0, -0.08, 0.90);
                Rotation currentRot = new Rotation(0.0f, 0.0f, true);
                int boostTicks = 0;
                int awaitingTicks = 0;
                int fireworkSkip = 0;
                int launches = 0;
                int fastTick = -1;
                double lowest = pos.y;
                double highest = pos.y;
                double distance = 0.0;

                for (int tick = 0; tick < 400; tick++) {
                    boolean boostActive = boostTicks > 0;
                    boolean awaitingSpawn = awaitingTicks > 0;
                    boolean fireworkReady = !boostActive && !awaitingSpawn && fireworkSkip <= 0;
                    boolean rocketCruise = boostActive || awaitingSpawn || fireworkReady;

                    float desiredPitch;
                    if (rocketCruise) {
                        glideState.phase = ElytraFly.GrimGlidePhase.LEVEL;
                        desiredPitch = ElytraFly.computeGrimCruisePitch(pos.y - holdY, 40.0f);
                    } else {
                        desiredPitch = ElytraFly.computeGrimTargetPitch(
                                glideState,
                                vel.horizontalDistance(),
                                pos.y - holdY,
                                true,
                                false,
                                false,
                                40.0f,
                                35.0f,
                                30.0 / 20.0,
                                18.0 / 20.0
                        );
                    }

                    Rotation nextRot = ElytraFly.stepSilentRotation(currentRot, 0.0f, desiredPitch, 12.0f);
                    boolean settled = Math.abs(desiredPitch - nextRot.pitch()) <= 8.0f;
                    manager.setRotationTarget(
                            new RotationTarget(nextRot, null, List.of(),
                                    2, 0.5f, false, MovementCorrection.SILENT, null),
                            8, module);
                    try {
                        updateRotationManager(new Rotation(0.0f, 0.0f, true));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                    assertTrue(manager.ownsActiveRotation(module));

                    EventSync syncEvent = new EventSync(0.0f, 0.0f);
                    manager.onSync(syncEvent);
                    float packetYaw = manager.resolvePacketYaw(syncEvent.getYaw());
                    float packetPitch = manager.resolvePacketPitch();
                    assertEquals(0.0f, packetYaw, 1.0E-4f);
                    assertTrue(Math.abs(packetPitch) <= 90.0f);

                    if (settled && vel.length() < 30.0 / 20.0 && fireworkReady) {
                        session.sendPacket(new ServerboundUseItemPacket(
                                InteractionHand.MAIN_HAND, tick + 1, packetYaw, packetPitch));
                        launches++;
                        awaitingTicks = 2;
                        fireworkSkip = 5;
                    }
                    if (awaitingTicks > 0) {
                        awaitingTicks--;
                        if (awaitingTicks == 0) boostTicks = 20;
                    }
                    if (fireworkSkip > 0) fireworkSkip--;

                    currentRot = new Rotation(packetYaw, packetPitch, true);
                    if (boostTicks > 0) {
                        vel = ElytraFlightPhysics.rocket(vel, currentRot);
                        boostTicks--;
                    }
                    vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                    pos = pos.add(vel);
                    distance += vel.horizontalDistance();
                    lowest = Math.min(lowest, pos.y);
                    highest = Math.max(highest, pos.y);
                    if (fastTick < 0 && vel.horizontalDistance() >= 30.0 / 20.0) fastTick = tick;

                    ServerboundMovePlayerPacket.PosRot move = new ServerboundMovePlayerPacket.PosRot(
                            pos.x, pos.y, pos.z, packetYaw, packetPitch, false, false);
                    session.sendPacket(move);
                    manager.onPacketSend(new PacketEvent.Send(move));
                    session.advanceTick();
                }
                finalY[0] = pos.y;
                minY[0] = lowest;
                maxY[0] = highest;
                totalHorizontalDist[0] = distance;
                rocketLaunches[0] = launches;
                firstFastTick[0] = fastTick;
            });

            double avgHorizontal = totalHorizontalDist[0] / 400.0;
            assertTrue(rocketLaunches[0] >= 8,
                    () -> "Auto-firework must relaunch during cruise, launches=" + rocketLaunches[0]);
            assertTrue(avgHorizontal > 1.55,
                    () -> "Rocket-cruise GRIM flight must exceed 31 b/s (1.55 b/t), avg=" + avgHorizontal);
            assertTrue(finalY[0] >= 119.0 && finalY[0] <= 124.0,
                    () -> "Rocket-cruise must hold altitude near 121, finalY=" + finalY[0]);
            assertTrue(minY[0] >= 118.0, () -> "Rocket-cruise dipped too low, minY=" + minY[0]);
            assertTrue(maxY[0] <= 124.0, () -> "Rocket-cruise climbed too high, maxY=" + maxY[0]);
            assertTrue(firstFastTick[0] >= 0 && firstFastTick[0] <= 10,
                    () -> "Rocket-cruise must accelerate quickly, firstFastTick=" + firstFastTick[0]);
            assertTrue(report.passed(), () -> "GRIM rocket cruise violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void grimPitchControllerHonorsManualInputsAndNearGroundLevelFlight() {
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        assertEquals(0.0f, ElytraFly.computeGrimTargetPitch(
                state, 0.5, 0.0, false, false, false, 40.0f, 35.0f, 1.5, 0.9), 1.0E-4f);
        assertEquals(-40.0f, ElytraFly.computeGrimTargetPitch(
                state, 0.5, 0.0, true, true, false, 40.0f, 35.0f, 1.5, 0.9), 1.0E-4f);
        assertEquals(35.0f, ElytraFly.computeGrimTargetPitch(
                state, 0.5, 0.0, true, false, true, 40.0f, 35.0f, 1.5, 0.9), 1.0E-4f);

        // Slow open-air entry pitches down to accelerate; overspeed pitches up (CLIMB) to bleed speed into lift.
        float slowPitch = ElytraFly.computeGrimTargetPitch(
                state, 0.90, 0.0, true, false, false, 40.0f, 35.0f, 1.5, 0.9);
        assertEquals(ElytraFly.GrimGlidePhase.DIVE, state.phase);
        assertTrue(slowPitch > 0.0f && slowPitch <= 35.0f, "Slow glide should dive, pitch=" + slowPitch);

        float fastPitch = ElytraFly.computeGrimTargetPitch(
                state, 2.00, 0.0, true, false, false, 40.0f, 35.0f, 1.5, 0.9);
        assertEquals(ElytraFly.GrimGlidePhase.CLIMB, state.phase);
        assertTrue(fastPitch < 0.0f && fastPitch >= -25.0f, "Overspeed glide should climb, pitch=" + fastPitch);

        assertEquals(0.0f, ElytraFly.computeGrimTargetPitch(
                state, 1.50, 0.0, true, false, false, 40.0f, 35.0f, 1.5, 0.9), 1.0E-4f);
        assertEquals(ElytraFly.GrimGlidePhase.LEVEL, state.phase);

        assertEquals(0.0f, ElytraFly.computeGrimCruisePitch(0.0, 40.0f), 1.0E-4f);
        assertEquals(-20.0f, ElytraFly.computeGrimCruisePitch(-1.0, 40.0f), 1.0E-4f);
        assertEquals(5.0f, ElytraFly.computeGrimCruisePitch(2.0, 40.0f), 1.0E-4f);
    }

    @Test
    void grimBounceAcceleratesWithAscentRecastWithoutFireworksOrVelocityOverrides() {
        double groundY = 64.0;
        Vec3 pos = new Vec3(0.0, groundY, 0.0);
        Vec3 vel = Vec3.ZERO;
        boolean onGround = true;
        boolean fallFlying = false;
        ElytraRecastUtil.JumpSequence recast = null;
        boolean previousAppliedJump = false;
        ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
        Rotation currentRot = new Rotation(0.0f, 0.0f, true);
        double holdY = groundY;

        Vec3 sprintPos = new Vec3(0.0, groundY, 0.0);
        Vec3 sprintVel = Vec3.ZERO;
        boolean sprintGround = true;
        double peakHorizontalSpeed = 0.0;
        double peakGlideGain = 0.0;
        double glideStartSpeed = 0.0;
        int glideStarts = 0;
        int groundBounces = 0;
        int ascendingGlideStarts = 0;

        for (int tick = 0; tick < 400; tick++) {
            MovementInputEvent input = new MovementInputEvent(
                    new Input(true, false, false, false, false, false, false));

            var baseline = VanillaPhysicsStepper.predictNext(sprintPos, sprintVel, sprintGround, groundY,
                    VanillaPhysicsStepper.DEFAULT_SLIPPERINESS, 0, 0.0, 1.0f, 0.0f,
                    sprintGround, false, true, 0.0f);
            sprintPos = baseline.position();
            sprintVel = baseline.velocity();
            sprintGround = baseline.onGround();

            if (!fallFlying && !onGround) {
                if (recast != null && recast.finished(tick)) recast = null;
                if (recast == null) {
                    recast = new ElytraRecastUtil.JumpSequence(
                            ElytraRecastUtil.Mode.GRIM, previousAppliedJump, false, 0);
                }
            }

            // Bounce input runs before the recast so the recast press edge survives on ascent.
            ElytraFly.applyGrimBounceInput(input, fallFlying, onGround, vel.y, false);
            if (!fallFlying && !onGround && recast != null) {
                recast.apply(input, tick);
            }
            assertTrue(input.isSprint());

            boolean jump = input.isJump();
            if (!fallFlying && !onGround && jump && !previousAppliedJump) {
                fallFlying = true;
                glideStarts++;
                if (vel.y >= 0.0) ascendingGlideStarts++;
                glideStartSpeed = vel.horizontalDistance();
                recast = null;
                holdY = pos.y + 1.0;
                currentRot = new Rotation(0.0f, 0.0f, true);
            }
            previousAppliedJump = jump;

            if (onGround && jump) {
                groundBounces++;
            }

            Vec3 previousPos = pos;
            if (fallFlying) {
                float desiredPitch = ElytraFly.computeGrimTargetPitch(
                        glideState,
                        vel.horizontalDistance(),
                        pos.y - holdY,
                        pos.y - groundY > 8.0,
                        false,
                        false,
                        40.0f,
                        35.0f,
                        1.5,
                        0.9
                );
                currentRot = ElytraFly.stepSilentRotation(currentRot, 0.0f, desiredPitch, 12.0f);
                vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                peakGlideGain = Math.max(peakGlideGain, vel.horizontalDistance() - glideStartSpeed);
                pos = pos.add(vel);
                if (pos.y <= groundY) {
                    pos = new Vec3(pos.x, groundY, pos.z);
                    vel = new Vec3(vel.x, 0.0, vel.z);
                    onGround = true;
                    fallFlying = false;
                    recast = null;
                } else {
                    onGround = false;
                }
            } else {
                VanillaPhysicsStepper.StepResult step = VanillaPhysicsStepper.predictNext(
                        pos, vel, onGround, groundY, VanillaPhysicsStepper.DEFAULT_SLIPPERINESS,
                        0, 0.0,
                        input.isForward() ? 1.0f : 0.0f,
                        0.0f,
                        input.isJump(),
                        input.isSneak(),
                        input.isSprint(),
                        0.0f
                );
                pos = step.position();
                vel = step.velocity();
                onGround = step.onGround();
            }

            peakHorizontalSpeed = Math.max(peakHorizontalSpeed, pos.subtract(previousPos).horizontalDistance());
            assertTrue(pos.y >= groundY, "Player must never clip below ground");
        }

        assertTrue(sprintPos.z > 0.0, "Sprint-jump baseline must move forward");
        assertTrue(groundBounces >= 4, "Grim bounce should trigger ground jumps, got=" + groundBounces);
        assertTrue(glideStarts >= 4, "Grim bounce should recast fall-flying, got=" + glideStarts);
        assertTrue(ascendingGlideStarts >= 4,
                "Recast must open the glider while ascending, got=" + ascendingGlideStarts);
        assertTrue(peakGlideGain > 0.0, "Gliding must add horizontal speed between jumps");
        // Flat-ground no-rocket bounce is bounded by vanilla glide physics (~0.40 b/t vs ~0.36 sprint-jump);
        // rocket-assisted bounce and open-air glide are covered by the dedicated acceleration tests.
        assertTrue(pos.z > sprintPos.z * 1.12,
                "Bounce distance=" + pos.z + ", sprint-jump=" + sprintPos.z);
        assertTrue(peakHorizontalSpeed > 0.48,
                "Grim bounce should accelerate above normal sprint-jump (~0.33 b/t), peak=" + peakHorizontalSpeed);
    }

    @Test
    void grimNoFireworkBouncePitch75AcceleratesBeyondSprintJumpAndPassesGrim() {
        assertEquals(ElytraFly.GRIM_BOUNCE_PITCH, ElytraFly.grimBouncePitch(false), 1.0E-4f);
        assertEquals(0.0f, ElytraFly.grimBouncePitch(true), 1.0E-4f);

        // Landing while fall-flying still triggers jumpFromGround via applyGrimBounceInput.
        MovementInputEvent landingBounce = new MovementInputEvent(
                new Input(true, false, false, false, false, false, false));
        ElytraFly.applyGrimBounceInput(landingBounce, true, true, 0.0, false);
        assertTrue(landingBounce.isJump(), "Landing while fall-flying must press jump for bounce boost");
        assertTrue(landingBounce.isSprint(), "Landing while fall-flying must preserve sprint");

        double groundY = 64.0;
        Rotation bounceRot = new Rotation(0.0f, ElytraFly.grimBouncePitch(false), true);
        final double[] finalZ = new double[1];
        final double[] peakSpeed = new double[1];
        final int[] bounces = new int[1];

        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            Vec3 pos = new Vec3(0.0, groundY, 0.0);
            Vec3 vel = Vec3.ZERO;
            boolean onGround = true;
            for (int tick = 0; tick < 200; tick++) {
                MovementInputEvent input = new MovementInputEvent(
                        new Input(true, false, false, false, false, false, false));
                ElytraFly.applyGrimBounceInput(input, !onGround, onGround, vel.y, false);
                if (onGround && input.isJump()) {
                    vel = new Vec3(vel.x, 0.42, vel.z + 0.2);
                    onGround = false;
                    bounces[0]++;
                }
                vel = ElytraFlightPhysics.glide(vel, bounceRot, 0.08);
                pos = pos.add(vel);
                if (pos.y <= groundY) {
                    pos = new Vec3(pos.x, groundY, pos.z);
                    vel = new Vec3(vel.x, 0.0, vel.z);
                    onGround = true;
                }
                peakSpeed[0] = Math.max(peakSpeed[0], vel.horizontalDistance());
                session.sendPacket(new ServerboundMovePlayerPacket.PosRot(
                        pos.x, pos.y, pos.z, bounceRot.yaw(), bounceRot.pitch(), onGround, false));
                session.advanceTick();
            }
            finalZ[0] = pos.z;
        });

        double avgSpeed = finalZ[0] / 200.0;
        assertTrue(bounces[0] >= 15, "75-deg Grim bounce should bounce rapidly, bounces=" + bounces[0]);
        assertTrue(avgSpeed > 1.20, "No-firework Grim bounce should exceed 24 b/s avg, got=" + avgSpeed);
        assertTrue(peakSpeed[0] > 1.60, "No-firework Grim bounce peak should exceed 32 b/s, got=" + peakSpeed[0]);
        assertTrue(report.passed(), () -> "Grim bounce flagged GrimAC:\n" + report.summary());
    }

    @Test
    void grimBounceWithAutoFireworkAcceleratesToRocketCruiseSpeed() {
        double groundY = 64.0;
        Vec3 pos = new Vec3(0.0, groundY, 0.0);
        Vec3 vel = Vec3.ZERO;
        boolean onGround = true;
        boolean fallFlying = false;
        ElytraRecastUtil.JumpSequence recast = null;
        boolean previousAppliedJump = false;
        ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
        Rotation currentRot = new Rotation(0.0f, 0.0f, true);
        double holdY = groundY;
        int boostTicks = 0;
        int awaitingTicks = 0;
        int fireworkSkip = 0;
        int rocketLaunches = 0;
        int firstFastTick = -1;
        int glideStarts = 0;
        int groundJumps = 0;
        double maxAltitude = 0.0;
        double peakHorizontalSpeed = 0.0;

        Vec3 sprintPos = new Vec3(0.0, groundY, 0.0);
        Vec3 sprintVel = Vec3.ZERO;
        boolean sprintGround = true;

        for (int tick = 0; tick < 400; tick++) {
            MovementInputEvent input = new MovementInputEvent(
                    new Input(true, false, false, false, false, false, false));

            var baseline = VanillaPhysicsStepper.predictNext(sprintPos, sprintVel, sprintGround, groundY,
                    VanillaPhysicsStepper.DEFAULT_SLIPPERINESS, 0, 0.0, 1.0f, 0.0f,
                    sprintGround, false, true, 0.0f);
            sprintPos = baseline.position();
            sprintVel = baseline.velocity();
            sprintGround = baseline.onGround();

            if (!fallFlying && !onGround) {
                if (recast != null && recast.finished(tick)) recast = null;
                if (recast == null) {
                    recast = new ElytraRecastUtil.JumpSequence(
                            ElytraRecastUtil.Mode.GRIM, previousAppliedJump, false, 0);
                }
            }
            ElytraFly.applyGrimBounceInput(input, fallFlying, onGround, vel.y, false);
            if (!fallFlying && !onGround && recast != null) {
                recast.apply(input, tick);
            }

            boolean jump = input.isJump();
            if (!fallFlying && !onGround && jump && !previousAppliedJump) {
                fallFlying = true;
                glideStarts++;
                recast = null;
                holdY = pos.y + 1.0;
                currentRot = new Rotation(0.0f, 0.0f, true);
            }
            previousAppliedJump = jump;
            if (onGround && jump) {
                groundJumps++;
            }

            Vec3 previousPos = pos;
            if (fallFlying) {
                boolean boostActive = boostTicks > 0;
                boolean awaitingSpawn = awaitingTicks > 0;
                boolean fireworkReady = !boostActive && !awaitingSpawn && fireworkSkip <= 0;
                boolean rocketCruise = boostActive || awaitingSpawn || fireworkReady;
                float desiredPitch;
                if (rocketCruise) {
                    glideState.phase = ElytraFly.GrimGlidePhase.LEVEL;
                    desiredPitch = ElytraFly.computeGrimCruisePitch(pos.y - holdY, 40.0f);
                } else {
                    desiredPitch = ElytraFly.computeGrimTargetPitch(
                            glideState,
                            vel.horizontalDistance(),
                            pos.y - holdY,
                            pos.y - groundY > 8.0,
                            false,
                            false,
                            40.0f,
                            35.0f,
                            1.5,
                            0.9
                    );
                }
                Rotation nextRot = ElytraFly.stepSilentRotation(currentRot, 0.0f, desiredPitch, 12.0f);
                boolean settled = Math.abs(desiredPitch - nextRot.pitch()) <= 8.0f;
                if (settled && vel.length() < 1.5 && fireworkReady) {
                    rocketLaunches++;
                    awaitingTicks = 2;
                    fireworkSkip = 5;
                }
                if (awaitingTicks > 0) {
                    awaitingTicks--;
                    if (awaitingTicks == 0) boostTicks = 20;
                }
                if (fireworkSkip > 0) fireworkSkip--;

                currentRot = nextRot;
                if (boostTicks > 0) {
                    vel = ElytraFlightPhysics.rocket(vel, currentRot);
                    boostTicks--;
                }
                vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                pos = pos.add(vel);
                maxAltitude = Math.max(maxAltitude, pos.y - groundY);
                if (pos.y <= groundY) {
                    pos = new Vec3(pos.x, groundY, pos.z);
                    vel = new Vec3(vel.x, 0.0, vel.z);
                    onGround = true;
                    fallFlying = false;
                    recast = null;
                } else {
                    onGround = false;
                }
            } else {
                VanillaPhysicsStepper.StepResult step = VanillaPhysicsStepper.predictNext(
                        pos, vel, onGround, groundY, VanillaPhysicsStepper.DEFAULT_SLIPPERINESS,
                        0, 0.0,
                        input.isForward() ? 1.0f : 0.0f,
                        0.0f,
                        input.isJump(),
                        input.isSneak(),
                        input.isSprint(),
                        0.0f
                );
                pos = step.position();
                vel = step.velocity();
                onGround = step.onGround();
            }

            double horizontal = pos.subtract(previousPos).horizontalDistance();
            peakHorizontalSpeed = Math.max(peakHorizontalSpeed, horizontal);
            if (firstFastTick < 0 && horizontal >= 1.5) firstFastTick = tick;
            assertTrue(pos.y >= groundY, "Player must never clip below ground");
        }

        double avgHorizontal = pos.z / 400.0;
        assertTrue(glideStarts >= 1 && groundJumps >= 1,
                "Expected a ground jump followed by glider open, jumps=" + groundJumps + ", starts=" + glideStarts);
        assertTrue(rocketLaunches >= 5,
                "Auto-firework should launch repeatedly, launches=" + rocketLaunches);
        assertTrue(avgHorizontal > 1.45,
                () -> "Rocket-assisted bounce must exceed 29 b/s, avg=" + avgHorizontal);
        assertTrue(peakHorizontalSpeed > 1.45,
                "Rocket-assisted bounce peak too low, peak=" + peakHorizontalSpeed);
        assertTrue(pos.z > sprintPos.z * 3.0,
                "Rocket bounce distance=" + pos.z + ", sprint-jump=" + sprintPos.z);
        assertTrue(firstFastTick >= 0 && firstFastTick <= 15,
                "Rocket bounce accelerated too slowly, tick=" + firstFastTick);
        assertTrue(maxAltitude <= 5.0,
                "Rocket bounce climbed too high above ground, max=" + maxAltitude);
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimModeNeverMutatesVelocityAndGuardsIdleBounceInput() throws Exception {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);

            // Idle player on ground must not jump in place or force sprint.
            MovementInputEvent idle = new MovementInputEvent(
                    new Input(false, false, false, false, false, false, false));
            ElytraFly.applyGrimBounceInput(idle, false, true, 0.0, false);
            assertFalse(idle.isJump());
            assertFalse(idle.isSprint());

            // Rising after jump with Space held must release jump so recast gets a clean edge.
            MovementInputEvent rising = new MovementInputEvent(
                    new Input(true, false, false, false, true, false, false));
            ElytraFly.applyGrimBounceInput(rising, false, false, 0.25, false);
            assertFalse(rising.isJump());
            assertTrue(rising.isSprint());

            // Verify onMove / onElytraTravel never touch velocity in Mode.GRIM.
            Method onMove = ElytraFly.class.getDeclaredMethod("onMove", PlayerMoveEvent.class);
            onMove.setAccessible(true);
            Vec3 initialMove = new Vec3(0.4, -0.08, 0.9);
            PlayerMoveEvent moveEvent = new PlayerMoveEvent(MoverType.SELF, initialMove);
            onMove.invoke(module, moveEvent);
            assertEquals(initialMove, moveEvent.getMovement());

            Method onElytraTravel = ElytraFly.class.getDeclaredMethod("onElytraTravel", ElytraTravelEvent.class);
            onElytraTravel.setAccessible(true);
            ElytraTravelEvent travelEvent = new ElytraTravelEvent(null, initialMove);
            onElytraTravel.invoke(module, travelEvent);
            assertEquals(initialMove, travelEvent.getVelocity());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void grimRejectsInvalidLaunchAndConflictingBounceInputs() {
        assertFalse(ElytraFly.canLaunchWithRotation(false, null, null, false));
        assertFalse(ElytraFly.canLaunchWithRotation(false, null, new EventSync(0, 91), false));
        assertFalse(ElytraFly.canLaunchWithRotation(false, null, new EventSync(Float.NaN, 0), false));
        EventSync cancelled = new EventSync(0, 0);
        cancelled.cancel();
        assertFalse(ElytraFly.canLaunchWithRotation(false, null, cancelled, false));
        ElytraFly.applyGrimBounceInput(null, false, true, 0, false);
        for (Input keys : List.of(new Input(true, true, false, false, false, false, false),
                new Input(true, false, false, false, false, true, false))) {
            MovementInputEvent input = new MovementInputEvent(keys);
            ElytraFly.applyGrimBounceInput(input, false, true, 0, false);
            assertFalse(input.isJump());
            assertFalse(input.isSprint());
        }
    }

    @Test
    void grimDefaultTargetExceedsVanillaGlideAndTracksConfiguredSpeedWithoutFireworks() {
        assertEquals(40.0, ElytraFly.grimTargetSpeed(30.0), 1.0E-6,
                "Saved/default 30 b/s must not cap GRIM at vanilla level-glide speed (~30.2 b/s)");
        assertEquals(55.0, ElytraFly.grimTargetSpeed(55.0), 1.0E-6);
        assertEquals(40.0, ElytraFly.grimTargetSpeed(Double.NaN), 1.0E-6);

        double targetSpeed = ElytraFly.grimTargetSpeed(30.0) / 20.0;
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        Vec3 pos = new Vec3(0.0, 220.0, 0.0);
        Vec3 vel = new Vec3(0.0, -0.08, 0.90);
        Rotation rotation = new Rotation(0.0f, 0.0f, true);
        double totalHorizontal = 0.0;
        double maxHorizontal = 0.0;
        int reachedTargetTick = -1;

        for (int tick = 0; tick < 400; tick++) {
            float desiredPitch = ElytraFly.computeGrimSpeedPitch(
                    state, vel.horizontalDistance(), 0.90, targetSpeed, 40.0f, 35.0f);
            rotation = ElytraFly.stepSilentRotation(rotation, 0.0f, desiredPitch, 12.0f);
            vel = ElytraFlightPhysics.glide(vel, rotation, 0.08);
            pos = pos.add(vel);
            double horizontal = vel.horizontalDistance();
            totalHorizontal += horizontal;
            maxHorizontal = Math.max(maxHorizontal, horizontal);
            if (reachedTargetTick < 0 && horizontal >= targetSpeed * 0.95) reachedTargetTick = tick;
        }

        assertTrue(reachedTargetTick >= 0 && reachedTargetTick <= 120,
                "No-firework GRIM must dive and reach target quickly, tick=" + reachedTargetTick);
        assertTrue(maxHorizontal >= targetSpeed * 0.97,
                "No-firework GRIM must reach configured target speed, max=" + maxHorizontal * 20.0);
        final double avgHorizontal = totalHorizontal / 400.0;
        assertTrue(avgHorizontal >= 1.75,
                () -> "No-firework GRIM must sustain >35 b/s instead of vanilla ~30 b/s, avg="
                        + avgHorizontal * 20.0);
        assertTrue(vel.horizontalDistance() >= targetSpeed * 0.97,
                "PI trim must not undershoot configured target, final=" + vel.horizontalDistance() * 20.0);
        assertTrue(pos.y > 100.0, "Glide must stay airborne during the test, y=" + pos.y);
    }

    @Test
    void grimRocketCruiseFiresRepeatedlyAndAcceleratesInRealTickLoop() {
        double targetSpeed = ElytraFly.grimTargetSpeed(30.0) / 20.0;
        assertTrue(targetSpeed >= 2.0, "GRIM cruise target must exceed rocket level cap (~1.67 b/t)");
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        double groundY = 64.0;
        double startY = 220.0;
        double holdY = startY + 1.0;
        Vec3 pos = new Vec3(0.0, startY, 0.0);
        Vec3 vel = new Vec3(0.0, -0.1495, 1.5086);
        Rotation rotation = new Rotation(0.0f, 0.0f, true);

        boolean active = false;
        int activeTicks = 0;
        int awaitingTicks = 0;
        int fireworkSkip = 0;
        int launches = 0;
        int firstLaunchTick = -1;
        int fastTick = -1;
        double totalHorizontal = 0.0;
        double maxHorizontal = 0.0;
        double minY = pos.y;
        double maxY = pos.y;

        for (int tick = 0; tick < 400; tick++) {
            double horizontal = vel.horizontalDistance();
            double altitudeError = pos.y - holdY;
            double groundDistance = pos.y - groundY;
            boolean openAir = groundDistance > 8.0;
            boolean boosting = active || awaitingTicks > 0;
            boolean canLaunch = !active && awaitingTicks <= 0 && fireworkSkip <= 0;
            boolean rocketAvailable = boosting || canLaunch;
            double recoverDrop = groundDistance <= 24.0 ? 4.0 : 24.0;
            boolean recovering = ElytraFly.updateGrimRocketRecovery(
                    state, true, rocketAvailable, boosting, openAir, false,
                    altitudeError, recoverDrop, 0.0);

            float desiredPitch;
            if (!openAir) {
                state.speedPitchTrim = 0.0;
                desiredPitch = 0.0f;
            } else if (recovering) {
                state.speedPitchTrim = 0.0;
                desiredPitch = boosting && altitudeError >= 0.0 ? 0.0f : -20.0f;
            } else if (boosting) {
                state.speedPitchTrim = 0.0;
                desiredPitch = 0.0f;
            } else {
                desiredPitch = ElytraFly.computeGrimSpeedPitch(
                        state, horizontal, 0.90, targetSpeed, 40.0f, 35.0f);
            }

            Rotation next = ElytraFly.stepSilentRotation(rotation, 0.0f, desiredPitch, 12.0f);
            boolean settled = Math.abs(desiredPitch - next.pitch()) <= 8.0f;
            if (ElytraFly.wantsGrimFirework(true, openAir, false, false, recovering, boosting,
                    settled, canLaunch, horizontal, targetSpeed, altitudeError, 0.0)) {
                launches++;
                if (firstLaunchTick < 0) firstLaunchTick = tick;
                awaitingTicks = 2;
                fireworkSkip = 5;
            }
            if (awaitingTicks > 0) {
                awaitingTicks--;
                if (awaitingTicks == 0) {
                    active = true;
                    activeTicks = 20;
                }
            }
            if (fireworkSkip > 0) fireworkSkip--;

            rotation = next;
            if (active) {
                vel = ElytraFlightPhysics.rocket(vel, rotation);
                activeTicks--;
                if (activeTicks <= 0) active = false;
            }
            vel = ElytraFlightPhysics.glide(vel, rotation, 0.08);
            pos = pos.add(vel);

            double moved = vel.horizontalDistance();
            totalHorizontal += moved;
            maxHorizontal = Math.max(maxHorizontal, moved);
            minY = Math.min(minY, pos.y);
            maxY = Math.max(maxY, pos.y);
            if (fastTick < 0 && moved >= targetSpeed * 0.95) fastTick = tick;
        }

        assertTrue(firstLaunchTick >= 0 && firstLaunchTick <= 5,
                "Kick firework must launch immediately from normal glide, tick=" + firstLaunchTick);
        assertTrue(launches >= 5, "Auto-firework must relaunch during GRIM cruise, launches=" + launches);
        assertTrue(fastTick >= 0 && fastTick <= 120,
                "Rocket cruise must accelerate past normal glide quickly, tick=" + fastTick);
        assertTrue(maxHorizontal >= targetSpeed * 0.97,
                "Rocket cruise must reach configured target speed, max=" + maxHorizontal * 20.0);
        final double avgHorizontal = totalHorizontal / 400.0;
        assertTrue(avgHorizontal >= 1.60,
                () -> "Rocket cruise must visibly beat vanilla ~30 b/s, avg=" + avgHorizontal * 20.0);
        assertTrue(minY >= holdY - 28.0,
                "Rocket recovery must bound altitude loss, minY=" + minY);
        assertTrue(maxY <= holdY + 6.0,
                "Rocket recovery must not balloon upward, maxY=" + maxY);
    }

    @Test
    void grimRocketRecoveryAndFireworkWantsRespectBoostWindow() {
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, false, true, false, true, false, -30.0, 24.0, 0.0));
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, false, false, true, false, -30.0, 24.0, 0.0));
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, -23.0, 24.0, 0.0));
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, -24.0, 24.0, 0.0));
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, true, true, false, -10.0, 24.0, 0.0));
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, true, true, false, 0.0, 24.0, 0.0),
                "Recovery stays active until the boost ends");
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, 0.0, 24.0, 0.0));
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, -30.0, 24.0, 0.0));
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, true, -30.0, 24.0, 0.0),
                "Manual Space/Shift input cancels recovery");
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, -30.0, 24.0, 0.0));
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, true, false, false, false, -30.0, 24.0, 0.0),
                "Near-ground flight stays level");
        assertTrue(ElytraFly.updateGrimRocketRecovery(state, true, true, false, true, false, -30.0, 24.0, 0.0));
        assertFalse(ElytraFly.updateGrimRocketRecovery(state, true, false, false, true, false, -30.0, 24.0, 0.0),
                "Recovery exits when no rocket can be launched");

        // Open-air kick boosts a slow entry but does not spam rockets during the dive.
        assertTrue(ElytraFly.wantsGrimFirework(true, true, false, false, false, false, true, true,
                1.51, 2.0, -1.0, 0.0));
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, false, false, false, true, true,
                1.70, 2.0, -1.0, 0.0));
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, false, false, true, true, true,
                1.51, 2.0, -1.0, 0.0), "No relaunch while a rocket is already boosting");
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, false, false, false, false, true,
                1.51, 2.0, -1.0, 0.0), "Launch waits for settled silent rotation");
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, false, false, false, true, false,
                1.51, 2.0, -1.0, 0.0), "Cooldown/boost/inventory gate blocks launch");
        assertTrue(ElytraFly.wantsGrimFirework(true, true, false, false, true, false, true, true,
                2.0, 2.0, -25.0, 0.0));
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, false, true, false, true, true,
                2.0, 2.0, 0.0, 0.0));
        assertTrue(ElytraFly.wantsGrimFirework(true, true, true, false, false, false, true, true,
                1.50, 2.0, -1.0, 0.0), "Manual climb may request boost while slow");
        assertFalse(ElytraFly.wantsGrimFirework(true, true, false, true, false, false, true, true,
                1.50, 2.0, -1.0, 0.0), "Manual dive never requests boost");
        assertTrue(ElytraFly.wantsGrimFirework(true, false, false, false, false, false, true, true,
                1.50, 2.0, -1.0, 0.0), "Near-ground bounce boosts at level pitch");
    }

    @Test
    void grimEventSyncConsumesQueuedFireworkAfterRotationManagerSilentOverride() throws Exception {
        ElytraFly module = new ElytraFly();
        EventBus bus = new EventBus();
        SyncProbe probe = new SyncProbe();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);
            Field queuedField = ElytraFly.class.getDeclaredField("queuedFireworkMode");
            queuedField.setAccessible(true);
            queuedField.set(module, ElytraFly.Mode.GRIM);

            RotationManager.INSTANCE.setRotationTarget(
                    new RotationTarget(new Rotation(0.0f, 20.0f), null, List.of(),
                            2, 0.5f, false, MovementCorrection.SILENT, null),
                    8, module);
            updateRotationManager(new Rotation(0.0f, 0.0f, true));
            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));

            bus.register(RotationManager.INSTANCE);
            bus.register(module);
            bus.register(probe);
            EventSync syncEvent = new EventSync(0.0f, 0.0f);
            bus.post(syncEvent);

            Rotation current = RotationManager.INSTANCE.getCurrentRotation();
            assertNotNull(current);
            assertTrue(syncEvent.isSilentRotation());
            assertEquals(current.yaw(), syncEvent.getYaw(), 0.0f);
            assertEquals(current.pitch(), syncEvent.getPitch(), 0.0f);
            assertTrue(ElytraFly.canLaunchWithRotation(true, current, syncEvent, true));
            assertNull(queuedField.get(module),
                    "EventSync handler at -1000 must consume queued GRIM firework after RotationManager priority 0");
            probe.assertObservedSilentRotationAfterManager(syncEvent, current);
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    private static final class SyncProbe {
        private boolean silentRotation;
        private float yaw;
        private float pitch;

        @EventHandler(priority = -1001)
        private void onSync(EventSync event) {
            silentRotation = event.isSilentRotation();
            yaw = event.getYaw();
            pitch = event.getPitch();
        }

        void assertObservedSilentRotationAfterManager(EventSync event, Rotation current) {
            assertTrue(silentRotation, "Probe at priority -1001 must run after ElytraFly and RotationManager");
            assertEquals(current.yaw(), yaw, 0.0f);
            assertEquals(current.pitch(), pitch, 0.0f);
            assertEquals(event.getYaw(), yaw, 0.0f);
            assertEquals(event.getPitch(), pitch, 0.0f);
        }
    }

    @Test
    void grimComfortRotationIsBoundedFiniteAndMirrored() {
        Rotation base = new Rotation(0.0f, 0.0f, true);
        Rotation positive = ElytraFly.stepSilentRotationComfort(base, 90.0f, 60.0f, 12.0f, 8.0f);
        Rotation negative = ElytraFly.stepSilentRotationComfort(base, -90.0f, -60.0f, 12.0f, 8.0f);
        assertTrue(Float.isFinite(positive.yaw()) && Float.isFinite(positive.pitch()));
        assertEquals(12.0f, positive.yaw(), 1.0E-4f);
        assertEquals(8.0f, positive.pitch(), 1.0E-4f);
        assertEquals(-positive.yaw(), negative.yaw(), 1.0E-4f);
        assertEquals(-positive.pitch(), negative.pitch(), 1.0E-4f);

        Rotation wrapped = ElytraFly.stepSilentRotationComfort(
                new Rotation(170.0f, 85.0f, true), -170.0f, 120.0f, 10.0f, 6.0f);
        assertTrue(Math.abs(RotationUtil.angleDifference(-170.0f, wrapped.yaw())) <= 10.0f + 1.0E-3f);
        assertEquals(90.0f, wrapped.pitch(), 1.0E-4f);

        Rotation nonFinite = ElytraFly.stepSilentRotationComfort(
                base, Float.NaN, Float.POSITIVE_INFINITY, 12.0f, 8.0f);
        assertTrue(Float.isFinite(nonFinite.yaw()) && Float.isFinite(nonFinite.pitch()));
        assertEquals(0.0f, nonFinite.yaw(), 1.0E-4f);
        assertEquals(0.0f, nonFinite.pitch(), 1.0E-4f);
        Rotation nullBase = ElytraFly.stepSilentRotationComfort(null, 45.0f, -30.0f, 12.0f, 8.0f);
        assertTrue(Float.isFinite(nullBase.yaw()) && Float.isFinite(nullBase.pitch()));
        assertEquals(-8.0f, nullBase.pitch(), 1.0E-4f);

        Rotation legacyPositive = ElytraFly.stepSilentRotation(base, 0.0f, 45.0f, 12.0f);
        Rotation legacyNegative = ElytraFly.stepSilentRotation(base, 0.0f, -45.0f, 12.0f);
        assertEquals(12.0f, legacyPositive.pitch(), 1.0E-4f);
        assertEquals(-12.0f, legacyNegative.pitch(), 1.0E-4f);
        Rotation legacyNonFinite = ElytraFly.stepSilentRotation(base, Float.NaN, Float.NaN, 12.0f);
        assertTrue(Float.isFinite(legacyNonFinite.yaw()) && Float.isFinite(legacyNonFinite.pitch()));
        assertTrue(ElytraFly.clampComfortPitchStep(12.0f) <= 8.0f);
        assertTrue(ElytraFly.clampComfortPitchStep(12.0f) > 0.0f);
    }

    @Test
    void grimPitchCommandSmoothingAndAntiWindupStayStable() {
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        state.pitchCommand = 0.0;
        float previous = 0.0f;
        for (int i = 0; i < 5; i++) {
            float next = ElytraFly.smoothGrimPitchCommand(state, 30.0f, 6.0f);
            float delta = next - previous;
            assertTrue(delta > 0.0f && delta <= 6.0f + 1.0E-4f, "pitch command delta=" + delta);
            previous = next;
        }
        assertEquals(30.0f, previous, 1.0E-4f);
        assertEquals(30.0f, ElytraFly.smoothGrimPitchCommand(state, 30.0f, 6.0f), 1.0E-4f,
                "settled pitch command must hold without overshoot");
        float reversed = ElytraFly.smoothGrimPitchCommand(state, -40.0f, 10.0f);
        assertEquals(20.0f, reversed, 1.0E-4f);
        float settledNegative = reversed;
        for (int i = 0; i < 5; i++) {
            settledNegative = ElytraFly.smoothGrimPitchCommand(state, -40.0f, 12.0f);
        }
        assertEquals(-40.0f, settledNegative, 1.0E-4f);
        float infiniteTarget = ElytraFly.smoothGrimPitchCommand(state, Float.POSITIVE_INFINITY, 6.0f);
        assertTrue(Float.isFinite(infiniteTarget));
        state.reset();
        assertNull(state.phase);
        assertEquals(0.0, state.speedPitchTrim, 0.0);
        assertTrue(Double.isNaN(state.pitchCommand));
        assertFalse(state.rocketRecovering);

        ElytraFly.GrimGlideState trim = new ElytraFly.GrimGlideState();
        for (int i = 0; i < 4; i++) {
            ElytraFly.computeGrimSpeedPitch(trim, 1.50, 0.90, 2.00, 40.0f, 35.0f);
        }
        double frozenTrim = trim.speedPitchTrim;
        assertTrue(frozenTrim > 0.0);
        for (int i = 0; i < 50; i++) {
            ElytraFly.computeGrimSpeedPitch(trim, 2.00, 0.90, 2.00, 40.0f, 35.0f);
        }
        assertEquals(frozenTrim, trim.speedPitchTrim, 1.0E-9, "deadband must stop integral windup");

        ElytraFly.GrimGlideState overspeed = new ElytraFly.GrimGlideState();
        for (int i = 0; i < 200; i++) {
            ElytraFly.computeGrimSpeedPitch(overspeed, 3.00, 0.90, 2.00, 40.0f, 35.0f);
        }
        assertEquals(-25.0, overspeed.speedPitchTrim, 1.0E-6);
        ElytraFly.GrimGlideState underspeed = new ElytraFly.GrimGlideState();
        for (int i = 0; i < 200; i++) {
            ElytraFly.computeGrimSpeedPitch(underspeed, 0.50, 0.90, 4.00, 40.0f, 35.0f);
        }
        assertEquals(35.0, underspeed.speedPitchTrim, 1.0E-6);
        assertEquals(0.0f, ElytraFly.computeGrimSpeedPitch(null, 1.0, 0.9, 2.0, 40.0f, 35.0f), 0.0f);
        assertEquals(0.0f, ElytraFly.computeGrimSpeedPitch(
                new ElytraFly.GrimGlideState(), Double.NaN, 0.9, 2.0, 40.0f, 35.0f), 0.0f);
    }

    @Test
    void grimSmoothRuntimeCruiseAcceleratesWithoutJerksOrPorpoising() {
        double targetSpeed = ElytraFly.grimTargetSpeed(30.0) / 20.0;
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        double startY = 260.0;
        double holdY = startY + 1.0;
        Vec3 pos = new Vec3(0.0, startY, 0.0);
        Vec3 vel = new Vec3(0.0, -0.1495, 1.5086);
        Rotation rotation = new Rotation(0.0f, 0.0f, true);
        state.pitchCommand = rotation.pitch();

        boolean active = false;
        int activeTicks = 0;
        int awaitingTicks = 0;
        int fireworkSkip = 0;
        int launches = 0;
        int firstLaunchTick = -1;
        int lastLaunchTick = Integer.MIN_VALUE;
        int fastTick = -1;
        double totalHorizontal = 0.0;
        double maxHorizontal = 0.0;
        double minY = pos.y;
        double maxY = pos.y;
        double maxPitchDelta = 0.0;

        for (int tick = 0; tick < 400; tick++) {
            double horizontal = vel.horizontalDistance();
            double altitudeError = pos.y - holdY;
            boolean openAir = true;
            boolean boosting = active || awaitingTicks > 0;
            boolean canLaunch = !active && awaitingTicks <= 0 && fireworkSkip <= 0;
            boolean rocketAvailable = boosting || canLaunch;
            boolean recovering = ElytraFly.updateGrimRocketRecovery(
                    state, true, rocketAvailable, boosting, openAir, false,
                    altitudeError, 18.0, 0.0);

            float rawPitch;
            if (recovering) {
                state.speedPitchTrim = 0.0;
                rawPitch = boosting && altitudeError >= 0.0 ? 0.0f : -40.0f * 0.375f;
            } else if (boosting) {
                state.speedPitchTrim = 0.0;
                rawPitch = 0.0f;
            } else {
                rawPitch = ElytraFly.computeGrimSpeedPitch(
                        state, horizontal, 0.90, targetSpeed, 40.0f, 35.0f);
            }
            float desiredPitch = ElytraFly.smoothGrimPitchCommand(state, rawPitch, 6.0f);
            Rotation next = ElytraFly.stepSilentRotationComfort(
                    rotation, 0.0f, desiredPitch, 12.0f, ElytraFly.clampComfortPitchStep(12.0f));
            maxPitchDelta = Math.max(maxPitchDelta, Math.abs(next.pitch() - rotation.pitch()));
            boolean settled = Math.abs(rawPitch - next.pitch()) <= 6.0f;
            if (ElytraFly.wantsGrimFirework(true, openAir, false, false, recovering, boosting,
                    settled, canLaunch, horizontal, targetSpeed, altitudeError, 0.0)) {
                launches++;
                if (firstLaunchTick < 0) firstLaunchTick = tick;
                if (lastLaunchTick != Integer.MIN_VALUE) {
                    assertTrue(tick - lastLaunchTick >= 20,
                            "Auto-firework relaunched before the boost window elapsed, interval="
                                    + (tick - lastLaunchTick));
                }
                lastLaunchTick = tick;
                awaitingTicks = 2;
                fireworkSkip = 5;
            }
            if (awaitingTicks > 0) {
                awaitingTicks--;
                if (awaitingTicks == 0) {
                    active = true;
                    activeTicks = 20;
                }
            }
            if (fireworkSkip > 0) fireworkSkip--;
            rotation = next;

            if (active) {
                vel = ElytraFlightPhysics.rocket(vel, rotation);
                activeTicks--;
                if (activeTicks <= 0) active = false;
            }
            vel = ElytraFlightPhysics.glide(vel, rotation, 0.08);
            pos = pos.add(vel);

            double moved = vel.horizontalDistance();
            totalHorizontal += moved;
            maxHorizontal = Math.max(maxHorizontal, moved);
            minY = Math.min(minY, pos.y);
            maxY = Math.max(maxY, pos.y);
            if (fastTick < 0 && moved >= targetSpeed * 0.95) fastTick = tick;
        }

        assertTrue(maxPitchDelta <= 8.0f + 1.0E-3f,
                "Comfort pitch step must stay bounded, max delta=" + maxPitchDelta);
        assertTrue(firstLaunchTick >= 0 && firstLaunchTick <= 8,
                "Kick firework should launch promptly once settled, tick=" + firstLaunchTick);
        assertTrue(launches >= 5, "Rocket cruise should relaunch during recovery, launches=" + launches);
        assertTrue(fastTick >= 0 && fastTick <= 120,
                "Smooth cruise must still reach target quickly, tick=" + fastTick);
        assertTrue(maxHorizontal >= 1.90,
                "Smooth cruise must still reach near target speed, max=" + maxHorizontal * 20.0);
        final double avgHorizontal = totalHorizontal / 400.0;
        assertTrue(avgHorizontal >= 1.60,
                () -> "Smooth rocket cruise must beat vanilla glide, avg=" + avgHorizontal * 20.0);
        assertTrue(minY >= holdY - 24.0,
                "Recovery must bound the altitude dip (no deep porpoising), minY=" + minY);
        assertTrue(maxY <= holdY + 4.0,
                "Recovery must not balloon upward, maxY=" + maxY);
    }

    @Test
    void grimNoFireworkDegradesToSmoothGlideWithoutStuckRecovery() {
        double targetSpeed = ElytraFly.grimTargetSpeed(30.0) / 20.0;
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        Vec3 pos = new Vec3(0.0, 300.0, 0.0);
        Vec3 vel = new Vec3(0.0, -0.08, 0.90);
        Rotation rotation = new Rotation(0.0f, 0.0f, true);
        state.pitchCommand = rotation.pitch();
        int reachedTick = -1;
        int launches = 0;
        double totalHorizontal = 0.0;
        double maxPitchDelta = 0.0;
        for (int tick = 0; tick < 400; tick++) {
            double horizontal = vel.horizontalDistance();
            // No rockets available: recovery must immediately cancel and speed control take over.
            boolean recovering = ElytraFly.updateGrimRocketRecovery(
                    state, true, false, false, true, false, -30.0, 18.0, 0.0);
            assertFalse(recovering);
            if (ElytraFly.wantsGrimFirework(true, true, false, false, recovering, false,
                    true, false, horizontal, targetSpeed, -30.0, 0.0)) {
                launches++;
            }
            float rawPitch = ElytraFly.computeGrimSpeedPitch(
                    state, horizontal, 0.90, targetSpeed, 40.0f, 35.0f);
            float desiredPitch = ElytraFly.smoothGrimPitchCommand(state, rawPitch, 6.0f);
            Rotation next = ElytraFly.stepSilentRotationComfort(
                    rotation, 0.0f, desiredPitch, 12.0f, ElytraFly.clampComfortPitchStep(12.0f));
            maxPitchDelta = Math.max(maxPitchDelta, Math.abs(next.pitch() - rotation.pitch()));
            rotation = next;
            vel = ElytraFlightPhysics.glide(vel, rotation, 0.08);
            pos = pos.add(vel);
            double moved = vel.horizontalDistance();
            totalHorizontal += moved;
            assertTrue(Double.isFinite(moved) && Float.isFinite(rotation.pitch()));
            if (reachedTick < 0 && moved >= targetSpeed * 0.95) reachedTick = tick;
        }
        assertEquals(0, launches, "No rockets must never queue a firework launch");
        assertTrue(maxPitchDelta <= 8.0f + 1.0E-3f, "Glide pitch step must stay bounded, delta=" + maxPitchDelta);
        assertTrue(reachedTick >= 0 && reachedTick <= 120,
                "No-firework glide must still accelerate from slow entry, tick=" + reachedTick);
        final double avgHorizontal = totalHorizontal / 400.0;
        assertTrue(avgHorizontal >= 1.70,
                () -> "No-firework glide must sustain target speed, avg=" + avgHorizontal * 20.0);
        assertTrue(vel.horizontalDistance() >= 1.90,
                "No-firework glide must end near target speed, final=" + vel.horizontalDistance() * 20.0);
        assertTrue(pos.y > 100.0, "Test glide must remain airborne, y=" + pos.y);
    }

    @Test
    void grimManualPitchCommandRespondsPromptlyAndReleasesSmoothly() {
        ElytraFly.GrimGlideState state = new ElytraFly.GrimGlideState();
        state.pitchCommand = 0.0;
        float previous = 0.0f;
        int ticksToClimb = 0;
        while (state.pitchCommand > -40.0 + 1.0E-4 && ticksToClimb < 12) {
            float next = ElytraFly.smoothGrimPitchCommand(state, -40.0f, 10.0f);
            assertTrue(next - previous >= -10.0f - 1.0E-4f && next - previous <= 0.0f);
            previous = next;
            ticksToClimb++;
        }
        assertTrue(ticksToClimb >= 3 && ticksToClimb <= 5,
                "Manual climb must respond within a few ticks, ticks=" + ticksToClimb);
        assertEquals(-40.0f, state.pitchCommand, 1.0E-4f);

        int ticksToRelease = 0;
        while (state.pitchCommand < -1.0E-4 && ticksToRelease < 12) {
            float next = ElytraFly.smoothGrimPitchCommand(state, 0.0f, 6.0f);
            assertTrue(next - previous <= 6.0f + 1.0E-4f);
            assertTrue(next >= previous);
            previous = next;
            ticksToRelease++;
        }
        assertTrue(ticksToRelease >= 5 && ticksToRelease <= 8,
                "Releasing manual input must settle smoothly, ticks=" + ticksToRelease);
        assertEquals(0.0f, state.pitchCommand, 1.0E-4f);
    }

    @Test
    void controlHoldAndTerrainGuardAreDampedAndFinite() {
        assertEquals(0.0f, ElytraFly.computeControlHoldPitch(0.0, 0.0, 40.0f, 35.0f), 1.0E-4f);
        float sinkCorrection = ElytraFly.computeControlHoldPitch(-0.15, 0.0, 40.0f, 35.0f);
        assertTrue(sinkCorrection < 0.0f && sinkCorrection > -10.0f);
        assertEquals(-40.0f, ElytraFly.computeControlHoldPitch(-3.0, 0.0, 40.0f, 35.0f), 1.0E-4f);
        assertEquals(35.0f, ElytraFly.computeControlHoldPitch(3.0, -2.0, 40.0f, 35.0f), 1.0E-4f);
        assertEquals(0.0f, ElytraFly.computeControlHoldPitch(Double.NaN, 0.0, 40.0f, 35.0f), 0.0f);
        assertEquals(0.0f, ElytraFly.computeControlHoldPitch(0.0, Double.POSITIVE_INFINITY, 40.0f, 35.0f), 0.0f);

        assertEquals(35.0f, ElytraFly.applyControlTerrainPitchGuard(35.0f, false, false, 0.0, 40.0f), 1.0E-4f);
        assertEquals(0.0f, ElytraFly.applyControlTerrainPitchGuard(35.0f, true, false, 0.0, 40.0f), 1.0E-4f);
        assertEquals(-10.0f, ElytraFly.applyControlTerrainPitchGuard(35.0f, true, true, -0.15, 40.0f), 1.0E-4f);
        assertEquals(-25.0f, ElytraFly.applyControlTerrainPitchGuard(-25.0f, true, true, -0.15, 40.0f), 1.0E-4f);
        assertEquals(-10.0f, ElytraFly.applyControlTerrainPitchGuard(-10.0f, true, true, 0.20, 40.0f), 1.0E-4f);
        assertEquals(0.0f, ElytraFly.applyControlTerrainPitchGuard(Float.NaN, false, false, 0.0, 40.0f), 0.0f);

        assertTrue(Float.isFinite(ElytraFly.computeControlSpeedPitch(1.0, 2.0, 40.0f, 35.0f)));
        assertEquals(0.0f, ElytraFly.computeControlSpeedPitch(1.0, 0.0, 40.0f, 35.0f), 0.0f);
        assertEquals(0.0f, ElytraFly.computeControlSpeedPitch(Double.NaN, 2.0, 40.0f, 35.0f), 0.0f);
    }

    @Test
    void fireworkSlotPrepRetriesWithinTimeoutThenCancelsAndDisableCleansState() throws Exception {
        assertEquals(ElytraFly.FireworkPrepAction.CANCEL,
                ElytraFly.fireworkPrepAction(1, false, true, false));
        assertEquals(ElytraFly.FireworkPrepAction.CANCEL,
                ElytraFly.fireworkPrepAction(1, true, false, false));
        assertEquals(ElytraFly.FireworkPrepAction.PROCEED,
                ElytraFly.fireworkPrepAction(1, true, true, false));
        assertEquals(ElytraFly.FireworkPrepAction.WAIT,
                ElytraFly.fireworkPrepAction(1, true, true, true));
        assertEquals(ElytraFly.FireworkPrepAction.WAIT,
                ElytraFly.fireworkPrepAction(10, true, true, true));
        assertEquals(ElytraFly.FireworkPrepAction.CANCEL,
                ElytraFly.fireworkPrepAction(11, true, true, true));

        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);
            Field queued = ElytraFly.class.getDeclaredField("queuedFireworkMode");
            Field pending = ElytraFly.class.getDeclaredField("pendingFireworkSlotPrep");
            Field pendingTicks = ElytraFly.class.getDeclaredField("pendingFireworkSlotPrepTicks");
            Field glideState = ElytraFly.class.getDeclaredField("grimGlideState");
            queued.setAccessible(true);
            pending.setAccessible(true);
            pendingTicks.setAccessible(true);
            glideState.setAccessible(true);
            queued.set(module, ElytraFly.Mode.GRIM);
            pending.setBoolean(module, true);
            pendingTicks.setInt(module, 7);
            ElytraFly.GrimGlideState state = (ElytraFly.GrimGlideState) glideState.get(module);
            state.speedPitchTrim = 12.0;
            state.pitchCommand = 15.0;
            state.rocketRecovering = true;

            RotationManager.INSTANCE.setRotationTarget(
                    new RotationTarget(new Rotation(0.0f, 10.0f), null, List.of(),
                            2, 0.5f, false, MovementCorrection.SILENT, null),
                    8, module);
            updateRotationManager(new Rotation(0.0f, 0.0f, true));
            assertTrue(RotationManager.INSTANCE.ownsActiveRotation(module));

            module.onDisable();
            assertNull(queued.get(module));
            assertFalse(pending.getBoolean(module));
            assertEquals(0, pendingTicks.getInt(module));
            assertFalse(RotationManager.INSTANCE.ownsActiveRotation(module));
            assertNull(state.phase);
            assertFalse(state.rocketRecovering);
            assertTrue(Double.isNaN(state.pitchCommand));
            assertEquals(0.0, state.speedPitchTrim, 0.0);
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    private static void updateRotationManager(Rotation playerRotation) throws Exception {
        Method update = RotationManager.class.getDeclaredMethod("update", Rotation.class);
        update.setAccessible(true);
        update.invoke(RotationManager.INSTANCE, playerRotation);
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(ElytraFly module, String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }

    private static void detachModule(ElytraFly module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
