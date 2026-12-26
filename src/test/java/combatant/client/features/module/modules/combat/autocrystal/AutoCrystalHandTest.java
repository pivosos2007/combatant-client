package combatant.client.features.module.modules.combat.autocrystal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AutoCrystalHandTest {
    @Test
    void keepsSelectedStackEvenWhenAnEarlierSlotAlsoMatches() {
        assertEquals(8, AutoCrystalInteractionUtil.matchingSlot(8, slot -> slot == 0 || slot == 8));
    }

    @Test
    void fallsBackToFirstMatchAndNeverSearchesOutsideHotbar() {
        assertEquals(2, AutoCrystalInteractionUtil.matchingSlot(4, slot -> slot == 2 || slot == 7));
        assertEquals(-1, AutoCrystalInteractionUtil.matchingSlot(9, slot -> slot >= 9));
        assertEquals(-1, AutoCrystalInteractionUtil.matchingSlot(-1, slot -> slot < 0));
        assertNull(AutoCrystalInteractionUtil.findCrystalHand(null));
        assertNull(AutoCrystalInteractionUtil.findObsidianHand(null));
    }
}
