/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AmbientParticleFieldPoolTest {
    @Test
    void clearRecyclesLiveObjectsAndKeepsThemForReuse() throws Exception {
        AmbientParticleField field = new AmbientParticleField();
        ArrayList<Object> sprites = liveList(field, "sprites");
        ArrayList<Object> dashes = liveList(field, "dashes");
        for (int i = 0; i < 3; i++) {
            sprites.add(new AmbientParticleField.Sprite());
            dashes.add(new AmbientParticleField.Dash());
        }

        field.clear();

        assertEquals(0, sprites.size());
        assertEquals(0, dashes.size());
        assertEquals(3, field.pooledSpriteCount());
        assertEquals(3, field.pooledDashCount());

        field.clear();

        assertEquals(3, field.pooledSpriteCount());
        assertEquals(3, field.pooledDashCount());
    }

    @Test
    void clearDoesNotGrowPoolsBeyondTheirCaps() throws Exception {
        AmbientParticleField field = new AmbientParticleField();
        ArrayList<Object> sprites = liveList(field, "sprites");
        ArrayList<Object> dashes = liveList(field, "dashes");
        for (int i = 0; i < AmbientParticleField.MAX_POOLED_SPRITES + 5; i++) {
            sprites.add(new AmbientParticleField.Sprite());
        }
        for (int i = 0; i < AmbientParticleField.MAX_POOLED_DASHES + 5; i++) {
            dashes.add(new AmbientParticleField.Dash());
        }

        field.clear();

        assertEquals(AmbientParticleField.MAX_POOLED_SPRITES, field.pooledSpriteCount());
        assertEquals(AmbientParticleField.MAX_POOLED_DASHES, field.pooledDashCount());

        sprites.add(new AmbientParticleField.Sprite());
        dashes.add(new AmbientParticleField.Dash());
        field.clear();
        assertEquals(AmbientParticleField.MAX_POOLED_SPRITES, field.pooledSpriteCount());
        assertEquals(AmbientParticleField.MAX_POOLED_DASHES, field.pooledDashCount());
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<Object> liveList(AmbientParticleField field, String name) throws Exception {
        Field list = AmbientParticleField.class.getDeclaredField(name);
        list.setAccessible(true);
        return (ArrayList<Object>) list.get(field);
    }
}
