/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import combatant.client.util.sound.event.SoundPlayEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class SoundRequestSnapshotTest {
    private static final Identifier RESOURCE = Identifier.fromNamespaceAndPath("combatant", "sounds/test.wav");

    @Test
    void acceptedParametersRetainEveryFieldAfterEventRequestChanges() {
        SoundDefinition definition = SoundDefinition.direct(RESOURCE);
        SoundRequest request = SoundRequest.create(definition, null);
        SoundPlayEvent event = new SoundPlayEvent(request);
        Vec3 position = new Vec3(1, 2, 3);
        Vec3 velocity = new Vec3(4, 5, 6);
        Vec3 direction = new Vec3(0, 0, 1);
        SoundEqualizer equalizer = SoundEqualizer.FLAT;
        event.request().setGain(0.75);
        request.setPitch(1.25);
        request.setLooping(true);
        request.setSpatial(true);
        request.setPosition(position);
        request.setRolloff(2);
        request.setReferenceDistance(3);
        request.setMaxDistance(40);
        request.setVelocity(velocity);
        request.setDirection(direction);
        request.setCone(60, 120, 0.5f);
        request.setAirAbsorption(2);
        request.setRoomRolloff(3);
        request.setEqualizer(equalizer);
        SoundRequest.Snapshot accepted = request.snapshot();

        // A retained event request cannot modify any field already admitted to playback.
        event.request().setGain(0);
        request.setPitch(2);
        request.setLooping(false);
        request.setSpatial(false);
        request.setPosition(null);
        request.setRolloff(0);
        request.setReferenceDistance(8);
        request.setMaxDistance(9);
        request.setVelocity(null);
        request.setDirection(null);
        request.setCone(90, 180, 0);
        request.setAirAbsorption(0);
        request.setRoomRolloff(0);
        request.setEqualizer(null);

        assertSame(definition, accepted.definition());
        assertEquals(0.75f, accepted.gain());
        assertEquals(1.25f, accepted.pitch());
        assertTrue(accepted.looping());
        assertTrue(accepted.spatial());
        assertSame(position, accepted.position());
        assertEquals(2f, accepted.rolloff());
        assertEquals(3f, accepted.referenceDistance());
        assertEquals(40f, accepted.maxDistance());
        assertSame(velocity, accepted.velocity());
        assertSame(direction, accepted.direction());
        assertEquals(60f, accepted.coneInnerAngle());
        assertEquals(120f, accepted.coneOuterAngle());
        assertEquals(0.5f, accepted.coneOuterGain());
        assertEquals(2f, accepted.airAbsorption());
        assertEquals(3f, accepted.roomRolloff());
        assertSame(equalizer, accepted.equalizer());
    }

    @Test
    void captureDoesNotReapplyDefinitionMultipliersOrDistanceDefaults() {
        SoundDefinition definition = new SoundDefinition(RESOURCE, RESOURCE, 2, 3,
                false, false, 1, 1, 64);
        SoundRequest request = SoundRequest.create(definition, null);
        request.setGain(0.25);
        request.setPitch(0.5);
        request.setReferenceDistance(80);
        SoundRequest.Snapshot first = request.snapshot();
        request.setGain(0.125);
        request.setMaxDistance(100);
        SoundRequest.Snapshot second = request.snapshot();
        assertEquals(0.25f, first.gain());
        assertEquals(0.5f, first.pitch());
        assertEquals(80f, first.referenceDistance());
        assertEquals(80f, first.maxDistance());
        assertEquals(0.125f, second.gain());
        assertEquals(100f, second.maxDistance());
        assertNull(first.equalizer());
    }
}
