/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerHealthResolverTest {
    @Test
    void missingEntityHasSafePresentationMaximum() {
        var expected = new PlayerHealthResolver.HealthSnapshot(0, 1, 0, false);
        assertEquals(expected, PlayerHealthResolver.resolve((LivingEntity) null));
        assertEquals(expected, PlayerHealthResolver.resolve((Player) null));
    }

    @Test
    void absentOrNearbyListScoreRetainsAbsorption() {
        var expected = new PlayerHealthResolver.HealthSnapshot(14, 24, 4, false);
        for (float score : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 13, 15}) {
            assertEquals(expected, PlayerHealthResolver.resolveObservation(10, 4, 20, true, score));
        }
    }

    @Test
    void thresholdIsInclusiveAndListScoreIsNotAddedToAbsorption() {
        assertEquals(new PlayerHealthResolver.HealthSnapshot(12, 20, 0, true),
                PlayerHealthResolver.resolveObservation(10, 4, 20, true, 12));
        assertEquals(new PlayerHealthResolver.HealthSnapshot(16, 20, 0, true),
                PlayerHealthResolver.resolveObservation(10, 4, 20, true, 16));
        assertEquals(new PlayerHealthResolver.HealthSnapshot(30, 30, 0, true),
                PlayerHealthResolver.resolveObservation(10, 4, 20, true, 30));
    }

    @Test
    void deadEntityNeverUsesListScore() {
        assertEquals(new PlayerHealthResolver.HealthSnapshot(0, 20, 0, false),
                PlayerHealthResolver.resolveObservation(0, 0, 20, false, 18));
    }

    @Test
    void positiveScoreCanReplaceZeroHealthOfLivingPlayer() {
        assertEquals(new PlayerHealthResolver.HealthSnapshot(1, 20, 0, true),
                PlayerHealthResolver.resolveObservation(0, 0, 20, true, 1));
    }

    @Test
    void entityValuesRetainExistingLowerBounds() {
        assertEquals(new PlayerHealthResolver.HealthSnapshot(0, 1, 0, false),
                PlayerHealthResolver.resolveObservation(-5, -2, 0, false, Float.NaN));
    }
}
