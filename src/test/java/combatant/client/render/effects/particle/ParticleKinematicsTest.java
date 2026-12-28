/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ParticleKinematicsTest {
    @Test
    void advanceMatchesWorldParticleVectorReference() {
        Vec3 pos = new Vec3(1.25, 64.5, -3.75);
        Vec3 motion = new Vec3(0.04, -0.12, 0.25);
        Vec3 rotationMotion = new Vec3(0.11, -0.07, 0.03);
        Vec3 prevPos = pos;
        Vec3 prevRotation = Vec3.ZERO;
        Vec3 rotation = Vec3.ZERO;
        ParticleKinematics kinematics = new ParticleKinematics();
        kinematics.resetPosition(pos.x, pos.y, pos.z);
        kinematics.resetRotation(0.0, 0.0, 0.0);
        kinematics.setVelocity(motion.x, motion.y, motion.z);
        kinematics.setAngularVelocity(rotationMotion.x, rotationMotion.y, rotationMotion.z);

        for (int step = 0; step < 48; step++) {
            prevPos = pos;
            prevRotation = rotation;
            pos = pos.add(motion);
            rotation = rotation.add(rotationMotion);
            motion = motion.scale(0.98);
            rotationMotion = rotationMotion.scale(0.98);
            kinematics.advance(0.98, 0.98);

            assertEquals(pos.x, kinematics.x(), 0.0);
            assertEquals(pos.y, kinematics.y(), 0.0);
            assertEquals(pos.z, kinematics.z(), 0.0);
            assertEquals(prevPos.x, kinematics.previousX(), 0.0);
            assertEquals(prevPos.y, kinematics.previousY(), 0.0);
            assertEquals(prevPos.z, kinematics.previousZ(), 0.0);
            assertEquals(motion.x, kinematics.velocityX(), 0.0);
            assertEquals(motion.y, kinematics.velocityY(), 0.0);
            assertEquals(motion.z, kinematics.velocityZ(), 0.0);
            assertEquals(rotation.x, kinematics.rotationX(), 0.0);
            assertEquals(rotation.y, kinematics.rotationY(), 0.0);
            assertEquals(rotation.z, kinematics.rotationZ(), 0.0);
            assertEquals(rotationMotion.x, kinematics.angularVelocityX(), 0.0);
            assertEquals(rotationMotion.y, kinematics.angularVelocityY(), 0.0);
            assertEquals(rotationMotion.z, kinematics.angularVelocityZ(), 0.0);

            for (float delta : new float[]{0.0f, 0.25f, 0.5f, 1.0f}) {
                assertEquals(Mth.lerp(delta, prevPos.x, pos.x), kinematics.interpolatedX(delta), 0.0);
                assertEquals(Mth.lerp(delta, prevPos.y, pos.y), kinematics.interpolatedY(delta), 0.0);
                assertEquals(Mth.lerp(delta, prevPos.z, pos.z), kinematics.interpolatedZ(delta), 0.0);
                assertEquals(prevPos.lerp(pos, delta).x, kinematics.interpolatedX(delta), 0.0);
                assertEquals(prevRotation.lerp(rotation, delta).y, kinematics.interpolatedRotationY(delta), 0.0);
            }
        }
    }

    @Test
    void positionStepPreservesPreviousAndAppliesCollisionCoordinates() {
        ParticleKinematics kinematics = new ParticleKinematics();
        kinematics.resetPosition(2.0, 3.0, 4.0);
        kinematics.setVelocity(0.5, -0.25, 0.0);
        kinematics.advancePosition();
        assertEquals(2.0, kinematics.previousX(), 0.0);
        assertEquals(3.0, kinematics.previousY(), 0.0);
        assertEquals(4.0, kinematics.previousZ(), 0.0);
        assertEquals(2.5, kinematics.x(), 0.0);
        assertEquals(2.75, kinematics.y(), 0.0);
        assertEquals(Mth.lerp(0.5, 2.0, 2.5), kinematics.interpolatedX(0.5f), 0.0);

        kinematics.setPosition(-1.0, 5.5, 9.25);
        assertEquals(2.0, kinematics.previousX(), 0.0);
        assertEquals(-1.0, kinematics.x(), 0.0);
        assertEquals(5.5, kinematics.y(), 0.0);
        assertEquals(9.25, kinematics.z(), 0.0);
        assertEquals(0.5, kinematics.velocityX(), 0.0);
        assertEquals(0.5, kinematics.interpolatedX(0.5f), 0.0);
    }

    @Test
    void distanceAndConstantVelocityDashStepMatchVectorMath() {
        ParticleKinematics kinematics = new ParticleKinematics();
        kinematics.resetPosition(1.0, 2.0, 3.0);
        Vec3 direction = new Vec3(0.3, -0.4, 0.5).normalize();
        double speed = 4.25;
        double tickSeconds = 0.05;
        Vec3 pos = new Vec3(1.0, 2.0, 3.0);
        kinematics.setVelocity(direction.x * speed * tickSeconds,
                direction.y * speed * tickSeconds,
                direction.z * speed * tickSeconds);
        for (int i = 0; i < 20; i++) {
            Vec3 previous = pos;
            pos = pos.add(direction.scale(speed * tickSeconds));
            kinematics.advancePosition();
            assertEquals(pos.x, kinematics.x(), 1e-12);
            assertEquals(pos.y, kinematics.y(), 1e-12);
            assertEquals(pos.z, kinematics.z(), 1e-12);
            assertEquals(previous.x, kinematics.previousX(), 1e-12);
            assertEquals(previous.y, kinematics.previousY(), 1e-12);
            assertEquals(previous.z, kinematics.previousZ(), 1e-12);
        }
        assertTrue(kinematics.distanceSquaredTo(1.0, 2.0, 3.0) > 0.0);
        assertEquals(pos.distanceToSqr(1.0, 2.0, 3.0), kinematics.distanceSquaredTo(1.0, 2.0, 3.0), 1e-12);
    }
}
