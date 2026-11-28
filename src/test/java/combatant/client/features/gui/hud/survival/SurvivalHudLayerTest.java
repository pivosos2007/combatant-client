/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.survival;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurvivalHudLayerTest {
    @Test
    void absorptionRetainsValuesAboveBaseMaximum() {
        var health = new SurvivalHudSnapshot.Health(10f, 20f, 40f);
        assertEquals(0.5f, health.baseRatio(), 1e-6f);
        assertEquals(2f, health.absorptionRatio(), 1e-6f);
    }

    @Test
    void protectionActsOnRemainingDamageAndIsCapped() {
        assertEquals(0.6f, SurvivalHudSnapshot.Armor.combinedReduction(0.6f, 0), 1e-6f);
        assertEquals(0.856f, SurvivalHudSnapshot.Armor.combinedReduction(0.6f, 16), 1e-6f);
        assertEquals(0.92f, SurvivalHudSnapshot.Armor.combinedReduction(0.6f, 20), 1e-6f);
        assertEquals(0.92f, SurvivalHudSnapshot.Armor.combinedReduction(0.6f, 30), 1e-6f);
        assertEquals(0f, SurvivalHudSnapshot.Armor.combinedReduction(0f, 0), 1e-6f);
    }

    @Test
    void lowDurabilityKeepsEquipmentOpenAtInclusiveThreshold() {
        assertFalse(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(74, 100, 25));
        assertTrue(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(75, 100, 25));
        assertTrue(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(99, 100, 25));
        assertFalse(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(100, 100, 0));
        assertFalse(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(0, 0, 100));
        assertTrue(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(0, 100, 100));
        assertFalse(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(2, 3, 33));
        assertTrue(SurvivalHudSnapshot.Armor.belowDurabilityThreshold(2, 3, 34));
    }

    @Test
    void foodAndSaturationAreIndependent() {
        var food = new SurvivalHudSnapshot.Food(16, 5);
        assertEquals(0.8f, food.hungerRatio(), 1e-6f);
        assertEquals(0.25f, food.saturationRatio(), 1e-6f);
    }
}
