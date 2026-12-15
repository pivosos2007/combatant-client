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
}
