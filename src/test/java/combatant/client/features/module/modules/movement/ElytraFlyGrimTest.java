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
        var wings = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA);
        wings.setDamageValue(wings.getMaxDamage() - 2);
        assertTrue(ElytraRecastUtil.isElytraUsable(wings));
        wings.setDamageValue(wings.getMaxDamage() - 1);
        assertFalse(ElytraRecastUtil.isElytraUsable(wings));
    }

    @Test
    void noSingleplayerServerHardGateExistsInElytraFly() throws Exception {
        String source = Files.readString(Path.of(
                "src/modules/features/module/src/main/java/combatant/client/features/module/modules/movement/ElytraFly.java"));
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
    void grimPitch40SustainsFlightFor400TicksWithoutFireworksAndPassesGrimAc() {
        ElytraFly module = new ElytraFly();
        try {
            EnumValue<ElytraFly.Mode> mode = findConfigValue(module, "elytrafly_mode", EnumValue.class);
            mode.set(ElytraFly.Mode.GRIM);
            module.setEnabled(true);

            ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
            RotationManager manager = RotationManager.INSTANCE;

            final double[] finalY = new double[1];
            final double[] totalHorizontalDist = new double[1];
            final boolean[] sawDive = new boolean[1];
            final boolean[] sawClimb = new boolean[1];

            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                Vec3 pos = new Vec3(0.0, 120.0, 0.0);
                Vec3 vel = new Vec3(0.0, -0.08, 0.90);
                Rotation currentRot = new Rotation(0.0f, 0.0f, true);

                for (int tick = 0; tick < 400; tick++) {
                    float desiredPitch = ElytraFly.computeGrimTargetPitch(
                            glideState,
                            vel.length(),
                            vel.horizontalDistance(),
                            vel.y,
                            true,
                            false,
                            false,
                            false,
                            40.0f,
                            40.0f
                    );
                    if (glideState.phase == ElytraFly.GrimGlidePhase.DIVE) sawDive[0] = true;
                    if (glideState.phase == ElytraFly.GrimGlidePhase.CLIMB) sawClimb[0] = true;

                    currentRot = ElytraFly.stepSilentRotation(
                            currentRot, 0.0f, desiredPitch, 12.0f);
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

                    // SimulationCheck has no expected position for raw glide packets.
                    // Independently solve straight flight along +Z from the actual packet pitch.
                    assertEquals(0.0f, packetYaw, 1.0E-4f);
                    assertTrue(Math.abs(packetPitch) <= 90.0f);
                    float radians = packetPitch * net.minecraft.util.Mth.DEG_TO_RAD;
                    double lift = Math.pow(Math.cos(radians), 2);
                    double fall = vel.y - 0.08 + 0.06 * lift;
                    double diveGain = Math.max(0.0, -fall) * 0.1 * lift;
                    double pull = Math.max(0.0, -net.minecraft.util.Mth.sin(radians)) * 0.04 * vel.z;
                    Vec3 expected = new Vec3(0.0, (fall + diveGain + 3.2 * pull) * 0.98f,
                            (vel.z + 0.9 * (diveGain - pull)) * 0.99f);
                    currentRot = new Rotation(packetYaw, packetPitch, true);
                    vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                    assertEquals(0.0, expected.distanceTo(vel), 1.0E-5, "Glide offset at tick " + tick);
                    pos = pos.add(vel);
                    totalHorizontalDist[0] += vel.horizontalDistance();

                    ServerboundMovePlayerPacket.PosRot move = new ServerboundMovePlayerPacket.PosRot(
                            pos.x, pos.y, pos.z, packetYaw, packetPitch, false, false);
                    session.sendPacket(move);
                    manager.onPacketSend(new PacketEvent.Send(move));
                    session.advanceTick();
                }
                finalY[0] = pos.y;
            });

            assertTrue(sawDive[0] && sawClimb[0], "Pitch40 must oscillate through both DIVE and CLIMB phases");
            assertTrue(finalY[0] >= 110.0,
                    () -> "Pitch40 must sustain altitude without fireworks, finalY=" + finalY[0]);
            assertTrue(totalHorizontalDist[0] > 400.0,
                    () -> "Pitch40 must sustain >20 b/s average speed, dist=" + totalHorizontalDist[0]);
            assertTrue(report.passed(), () -> "Grim Pitch40 violated GrimAC:\n" + report.summary());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void grimBounceAcceleratesWithRecastWithoutFireworksOrVelocityOverrides() {
        double groundY = 64.0;
        Vec3 pos = new Vec3(0.0, groundY, 0.0);
        Vec3 vel = Vec3.ZERO;
        boolean onGround = true;
        boolean fallFlying = false;
        ElytraRecastUtil.JumpSequence recast = null;
        ElytraFly.GrimGlideState glideState = new ElytraFly.GrimGlideState();
        Rotation currentRot = new Rotation(0.0f, 0.0f, true);

        Vec3 sprintPos = pos;
        Vec3 sprintVel = Vec3.ZERO;
        boolean sprintGround = true;
        double peakHorizontalSpeed = 0.0;
        double peakGlideGain = 0.0;
        double glideStartSpeed = 0.0;
        int glideStarts = 0;
        int groundBounces = 0;

        for (int tick = 0; tick < 120; tick++) {
            MovementInputEvent input = new MovementInputEvent(
                    new Input(true, false, false, false, false, false, false));

            var baseline = VanillaPhysicsStepper.predictNext(sprintPos, sprintVel, sprintGround, groundY,
                    VanillaPhysicsStepper.DEFAULT_SLIPPERINESS, 0, 0.0, 1.0f, 0.0f,
                    sprintGround, false, true, 0.0f);
            sprintPos = baseline.position();
            sprintVel = baseline.velocity();
            sprintGround = baseline.onGround();

            if (fallFlying && onGround) {
                fallFlying = false;
                recast = null;
            }

            if (!fallFlying && !onGround && vel.y < 0.0) {
                if (recast == null) {
                    recast = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.GRIM, false, false, 0);
                }
                recast.apply(input, tick);
                boolean recastJump = input.isJump();
                ElytraFly.applyGrimBounceInput(input, false, false, vel.y, false);
                assertEquals(recastJump, input.isJump());
                assertTrue(input.isSprint());
                if (input.isJump()) {
                    fallFlying = true;
                    glideStarts++;
                    glideStartSpeed = vel.horizontalDistance();
                    recast = null;
                }
            } else {
                recast = null;
                ElytraFly.applyGrimBounceInput(input, fallFlying, onGround, vel.y, false);
            }

            if (onGround && input.isJump()) {
                groundBounces++;
            }

            Vec3 previousPos = pos;
            if (fallFlying) {
                float desiredPitch = ElytraFly.computeGrimTargetPitch(
                        glideState,
                        vel.length(),
                        vel.horizontalDistance(),
                        vel.y,
                        false,
                        pos.y - groundY <= 2.5,
                        false,
                        false,
                        40.0f,
                        40.0f
                );
                currentRot = ElytraFly.stepSilentRotation(
                        currentRot, 0.0f, desiredPitch, 12.0f);
                vel = ElytraFlightPhysics.glide(vel, currentRot, 0.08);
                peakGlideGain = Math.max(peakGlideGain, vel.horizontalDistance() - glideStartSpeed);
                pos = pos.add(vel);
                if (pos.y <= groundY) {
                    pos = new Vec3(pos.x, groundY, pos.z);
                    vel = new Vec3(vel.x * 0.91, 0.0, vel.z * 0.91);
                    onGround = true;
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

            // Ground friction is applied after displacement, so velocity is for the next tick.
            peakHorizontalSpeed = Math.max(peakHorizontalSpeed, pos.subtract(previousPos).horizontalDistance());
            assertTrue(pos.y >= groundY, "Player must never clip below ground");
        }

        assertTrue(groundBounces >= 2, "Grim bounce should trigger multiple ground jumps, got=" + groundBounces);
        assertTrue(glideStarts >= 2, "Grim bounce should recast fall-flying after apex, got=" + glideStarts);
        assertTrue(peakGlideGain > 0.0, "Gliding must add horizontal speed between jumps");
        assertTrue(pos.z > sprintPos.z * 1.05, "Bounce distance=" + pos.z + ", sprint-jump=" + sprintPos.z);
        assertTrue(peakHorizontalSpeed > 0.65,
                "Grim bounce should accelerate above normal sprint-jump (~0.48 b/t), peak=" + peakHorizontalSpeed);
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
