/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.helpers;

import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class Particle3DTest {
    private static final Identifier TEXTURE = Identifier.parse("combatant:test_particle");

    @Test
    void primitiveUpdateMatchesVectorReference() {
        Vec3 pos = new Vec3(1.25, 64.5, -3.75);
        Vec3 velocity = new Vec3(0.125, -0.0625, 0.25);
        float drag = 0.91f;
        float gravity = 0.04f;
        Particle3D particle = new Particle3D(pos, velocity, 1_000L, 100L, 200L,
                0.5f, 0x80FF8040, TEXTURE, 2, drag, gravity, 0.15f);
        Vec3 referencePos = pos;
        Vec3 referenceVelocity = velocity;
        float referenceRotation = 0.0f;

        for (int step = 0; step < 64; step++) {
            Vec3 previous = referencePos;
            referencePos = referencePos.add(referenceVelocity);
            referenceVelocity = referenceVelocity.multiply(drag, drag, drag)
                    .add(0.0, -gravity, 0.0);
            referenceRotation += 0.15f;
            assertFalse(particle.update());

            for (float tickDelta : new float[]{0.0f, 0.25f, 0.5f, 1.0f}) {
                double expectedX = previous.lerp(referencePos, tickDelta).x;
                double expectedY = previous.lerp(referencePos, tickDelta).y;
                double expectedZ = previous.lerp(referencePos, tickDelta).z;
                assertEquals(expectedX, particle.interpolatedX(tickDelta), 0.0);
                assertEquals(expectedY, particle.interpolatedY(tickDelta), 0.0);
                assertEquals(expectedZ, particle.interpolatedZ(tickDelta), 0.0);
                Vec3 legacy = particle.interpolate(tickDelta);
                assertEquals(expectedX, legacy.x, 0.0);
                assertEquals(expectedY, legacy.y, 0.0);
                assertEquals(expectedZ, legacy.z, 0.0);
            }
            assertEquals(referenceRotation, particle.rotation(), 0.0f);
        }
    }

    @Test
    void metadataAndAlphaEnvelopeRemainUnchanged() {
        Particle3D particle = new Particle3D(new Vec3(0.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0),
                50L, 0L, 0L, 0.75f, 0x11223344, TEXTURE, 3, 0.9f, 0.0f, 1.0f);
        assertEquals(0.75f, particle.size());
        assertEquals(0x11223344, particle.color());
        assertEquals(TEXTURE, particle.texture());
        assertEquals(3, particle.textureIndex());
        assertEquals(1.0f, particle.alpha(), 0.05f);
        assertEquals(0.0f, particle.lifeProgress(), 0.01f);
    }
}
