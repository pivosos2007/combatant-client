/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SoundRequestTest {
    private static final Identifier RESOURCE = Identifier.fromNamespaceAndPath("combatant", "sounds/test.wav");

    @Test
    void defaultsAndOverridesResolveBeforeEventMutation() {
        SoundDefinition definition = new SoundDefinition(RESOURCE, RESOURCE, 2.0f, 0.5f,
                true, false, 1.5f, 2.0f, 12.0f);
        SoundRequest defaults = SoundRequest.create(definition, null);
        assertSame(definition, defaults.definition());
        assertEquals(2.0f, defaults.gain());
        assertEquals(0.5f, defaults.pitch());
        assertTrue(defaults.looping());
        assertFalse(defaults.spatial());
        assertEquals(Vec3.ZERO, defaults.position());
        assertEquals(12.0f, defaults.maxDistance());

        Vec3 position = new Vec3(1, 2, 3);
        SoundOptions options = SoundOptions.at(position).withGain(0.5).withPitch(0.01).withLooping(false)
                .withDistances(4, 1, -2);
        SoundRequest request = SoundRequest.create(definition, options);
        assertEquals(1.0f, request.gain());
        assertEquals(0.01f, request.pitch());
        assertFalse(request.looping());
        assertTrue(request.spatial());
        assertEquals(position, request.position());
        assertEquals(0.0f, request.rolloff());
        assertEquals(4.0f, request.referenceDistance());
        assertEquals(4.0f, request.maxDistance());
    }

    @Test
    void distanceNormalizationPreservesMaximumUntilExplicitReplacement() {
        SoundDefinition definition = SoundDefinition.direct(RESOURCE);
        SoundRequest request = SoundRequest.create(definition, SoundOptions.DEFAULT.withDistances(5, 2, -1));
        request.setReferenceDistance(7);
        assertEquals(7.0f, request.referenceDistance());
        assertEquals(7.0f, request.maxDistance());
        request.setReferenceDistance(-1);
        assertEquals(0.01f, request.referenceDistance());
        assertEquals(7.0f, request.maxDistance());
        request.setMaxDistance(-1);
        assertEquals(0.01f, request.maxDistance());
    }

    @Test
    void rejectsNonFiniteDefaultsAndOverridesBeforeClamping() {
        assertThrows(IllegalArgumentException.class, () -> new SoundDefinition(RESOURCE, RESOURCE,
                Float.NaN, 1, false, false, 1, 1, 64));
        assertThrows(IllegalArgumentException.class, () -> new SoundDefinition(RESOURCE, RESOURCE,
                1, 1, false, false, 1, 1, Float.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> SoundOptions.gain(Double.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> SoundOptions.DEFAULT.withPitch(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> SoundOptions.DEFAULT.withDistances(1, 64, Double.POSITIVE_INFINITY));
        assertEquals(0f, SoundOptions.gain(-1).gain());
        assertEquals(0.01f, SoundOptions.DEFAULT.withPitch(-1).pitch());
    }

    @Test
    void rejectsVectorsThatCannotBeRepresentedByNativeFloatComponents() {
        assertThrows(IllegalArgumentException.class, () -> SoundOptions.at(Double.MAX_VALUE, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> SoundSpatialization.at(null)
                .withVelocity(new Vec3(0, Double.NaN, 0)));
        assertThrows(IllegalArgumentException.class, () -> SoundSpatialization.at(null)
                .withCone(new Vec3(0, 0, Double.NEGATIVE_INFINITY), 90, 180, 0.5f));
        assertEquals(Vec3.ZERO, SoundSpatialization.at(null).position());
    }

    @Test
    void rejectsNonFiniteSpatialScalarsEvenWhenClampingWouldHideThem() {
        SoundSpatialization spatial = SoundSpatialization.at(null);
        assertThrows(IllegalArgumentException.class, () -> spatial.withCone(Vec3.ZERO, 90, Float.NaN, 0.5f));
        assertThrows(IllegalArgumentException.class, () -> spatial.withEnvironment(0, Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> spatial.withDistances(1, Float.NEGATIVE_INFINITY, 1));
        assertEquals(0f, spatial.withEnvironment(-1, 20).airAbsorption());
        assertEquals(10f, spatial.withEnvironment(-1, 20).roomRolloff());
    }

    @Test
    void rejectsOverflowOfFiniteMultipliersDuringResolution() {
        SoundDefinition loud = new SoundDefinition(RESOURCE, RESOURCE, Float.MAX_VALUE, 1,
                false, false, 1, 1, 64);
        SoundDefinition fast = new SoundDefinition(RESOURCE, RESOURCE, 1, Float.MAX_VALUE,
                false, false, 1, 1, 64);
        assertThrows(IllegalArgumentException.class, () -> SoundRequest.create(loud, SoundOptions.gain(2)));
        assertThrows(IllegalArgumentException.class, () -> SoundRequest.create(fast, SoundOptions.DEFAULT.withPitch(2)));
    }

    @Test
    void refusedEventMutationsLeavePreviousValuesIntact() {
        SoundRequest request = SoundRequest.create(SoundDefinition.direct(RESOURCE), null);
        request.setCone(90, 180, 0.5f);
        assertThrows(IllegalArgumentException.class, () -> request.setCone(45, 80, Float.NaN));
        assertEquals(90f, request.coneInnerAngle());
        assertEquals(180f, request.coneOuterAngle());
        assertEquals(0.5f, request.coneOuterGain());
        assertThrows(IllegalArgumentException.class, () -> request.setReferenceDistance(Double.MAX_VALUE));
        assertEquals(1f, request.referenceDistance());
        assertEquals(64f, request.maxDistance());
        assertThrows(IllegalArgumentException.class, () -> request.setGain(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> request.setPitch(Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> request.setRolloff(Double.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> request.setMaxDistance(Double.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> request.setAirAbsorption(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> request.setRoomRolloff(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> request.setPosition(new Vec3(0, Double.MAX_VALUE, 0)));
        assertThrows(IllegalArgumentException.class, () -> request.setVelocity(new Vec3(Double.NaN, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> request.setDirection(new Vec3(0, 0, Double.NaN)));
        assertEquals(1f, request.gain());
        assertEquals(1f, request.pitch());
        assertEquals(1f, request.rolloff());
        assertEquals(64f, request.maxDistance());
        assertEquals(0f, request.airAbsorption());
        assertEquals(0f, request.roomRolloff());
        assertEquals(Vec3.ZERO, request.position());
        assertEquals(Vec3.ZERO, request.velocity());
        assertEquals(Vec3.ZERO, request.direction());
    }
}
