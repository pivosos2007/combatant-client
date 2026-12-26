/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.profiles.VulcanProfile;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VelocityMechanicsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void blocksMcSneakFlickerRestoresActualInputAndNeverRepeatsState() {
        Input idle = new Input(false, false, false, false, false, false, false);
        Input sneakingMoving = new Input(true, false, false, false, false, true, false);
        for (Input actual : List.of(idle, sneakingMoving)) {
            Input[] sequence = Velocity.sneakFlickerSequence(actual);
            assertEquals(2, sequence.length);
            assertEquals(!actual.shift(), sequence[0].shift(), "first flicker must toggle the real sneak state");
            assertEquals(actual, sequence[1], "second packet must restore the exact local input");
            assertEquals(actual.forward(), sequence[0].forward());
            assertEquals(actual.backward(), sequence[0].backward());
            assertEquals(actual.left(), sequence[0].left());
            assertEquals(actual.right(), sequence[0].right());
            assertEquals(actual.jump(), sequence[0].jump());
            assertEquals(actual.sprint(), sequence[0].sprint());

            AuditReport report = AntiCheatSuite.of(new VulcanProfile()).run(session -> {
                if (actual.shift()) {
                    session.sendPacket(new ServerboundPlayerInputPacket(actual));
                } else {
                    session.sendPacket(new ServerboundPlayerInputPacket(sneakingMoving));
                    session.sendPacket(new ServerboundPlayerInputPacket(actual));
                }
                for (Input flicker : sequence) {
                    session.sendPacket(new ServerboundPlayerInputPacket(flicker));
                }
                session.advanceTick();
            });
            assertTrue(report.passed(),
                    () -> "BlocksMC sneak flicker violated Vulcan input state checks: " + report.summary());
        }
    }

    @Test
    void modifyVelocityUsesMotionFallbackForBothMotionPacketTypes() {
        Vec3 impulse = new Vec3(0.4, 0.3, -0.2);
        Vec3 current = new Vec3(0.6, 0.1, 0.8);

        Vec3 horizontalFromMotion = Velocity.modifyVelocityVector(
                impulse, current, 0.0, 1.0, 0.5, 0.7);
        assertEquals(0.3, horizontalFromMotion.x, 1e-9);
        assertEquals(0.3, horizontalFromMotion.y, 1e-9);
        assertEquals(0.4, horizontalFromMotion.z, 1e-9);

        Vec3 verticalFromMotion = Velocity.modifyVelocityVector(
                impulse, current, 1.0, 0.0, 0.5, 0.7);
        assertEquals(0.4, verticalFromMotion.x, 1e-9);
        assertEquals(0.07, verticalFromMotion.y, 1e-9);
        assertEquals(-0.2, verticalFromMotion.z, 1e-9);

        Vec3 fullModify = Velocity.modifyVelocityVector(
                impulse, current, 0.5, 0.25, 0.5, 0.7);
        assertEquals(0.2, fullModify.x, 1e-9);
        assertEquals(0.075, fullModify.y, 1e-9);
        assertEquals(-0.1, fullModify.z, 1e-9);
    }

    @Test
    void vulcanWindBurstWindowRequiresAnActualMaceSmash() {
        assertTrue(Velocity.isVulcan297WindBurstMace(true, 1, 1.5f, false));
        assertTrue(Velocity.isVulcan297WindBurstMace(true, 3, 4.0f, false));
        assertFalse(Velocity.isVulcan297WindBurstMace(true, 0, 4.0f, false),
                "a mace without Wind Burst must not arm velocity protection");
        assertFalse(Velocity.isVulcan297WindBurstMace(false, 2, 4.0f, false));
        assertFalse(Velocity.isVulcan297WindBurstMace(true, 2, 1.49f, false),
                "a flat mace swing must not arm the smash window");
        assertFalse(Velocity.isVulcan297WindBurstMace(true, 2, 4.0f, true),
                "fall flying must not arm the smash window");
    }

    @Test
    void spoofPacketsMatchSentRotationInsteadOfLeakingCameraYaw() {
        Rotation server = new Rotation(-170.0f, 10.0f, true);
        Rotation current = new Rotation(170.0f, -12.0f, true);

        float[] rotation = Velocity.resolvePacketRotation(0.0f, 0.0f, current, server);
        assertEquals(RotationUtil.withFixedYaw(170.0f, -170.0f), rotation[0], 1e-4f);
        assertEquals(-12.0f, rotation[1], 1e-4f);

        float[] cameraOnly = Velocity.resolvePacketRotation(33.0f, 88.0f, null, server);
        assertEquals(33.0f, cameraOnly[0], 1e-4f);
        assertEquals(88.0f, cameraOnly[1], 1e-4f);

        float[] clamped = Velocity.resolvePacketRotation(10.0f, 95.0f,
                new Rotation(20.0f, 120.0f, false), null);
        assertEquals(20.0f, clamped[0], 1e-4f);
        assertEquals(90.0f, clamped[1], 1e-4f);

        assertEquals(42.0f, Velocity.resolveServerSpoofYaw(42.0f, Rotation.ZERO), 1e-4f);
        assertEquals(42.0f, Velocity.resolveServerSpoofYaw(42.0f, null), 1e-4f);
        assertEquals(55.0f, Velocity.resolveServerSpoofYaw(42.0f,
                new Rotation(55.0f, 0.0f, true)), 1e-4f);
    }
}
