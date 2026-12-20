/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import com.fnt.geardiff.AttributeMath;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GearAttributeMathTest {
    private static AttributeMath.Mod add(double amount) {
        return new AttributeMath.Mod(AttributeMath.ADD_VALUE, amount);
    }

    @Test
    void swappingPreservesEffectsAndAppliesAllThreeOperationsInVanillaOrder() {
        var active = Map.of("weapon", add(5), "strength", add(3),
                "base_bonus", new AttributeMath.Mod(AttributeMath.ADD_MULTIPLIED_BASE, 0.5),
                "total_bonus", new AttributeMath.Mod(AttributeMath.ADD_MULTIPLIED_TOTAL, 0.2));
        // (1 base + 3 strength + 7 replacement) * 1.5 * 1.2; the old +5 must disappear.
        assertEquals(19.8, GearAttributeMath.afterSwap(1, active, Set.of("weapon"),
                Map.of("weapon", add(7))), 1e-9);
    }

    @Test
    void sameModifierIdReplacesRatherThanDoubleCounts() {
        var active = Map.of("shared", add(2));
        assertEquals(8, GearAttributeMath.afterSwap(1, active, Set.of(), Map.of("shared", add(7))), 1e-9);
    }

    @Test
    void emptySlotKeepsExternalAttackSpeedModifiers() {
        var active = Map.of("weapon", add(-2.4),
                "haste", new AttributeMath.Mod(AttributeMath.ADD_MULTIPLIED_TOTAL, 0.2));
        assertEquals(4.8, GearAttributeMath.afterSwap(4, active, Set.of("weapon"), Map.of()), 1e-9);
        assertEquals(1.92, GearAttributeMath.afterSwap(4, active, Set.of("weapon"),
                Map.of("weapon", add(-2.4))), 1e-9);
    }

    @Test
    void totalMultipliersComposeAndInputsRemainUntouched() {
        var active = new LinkedHashMap<>(Map.of("first", new AttributeMath.Mod(AttributeMath.ADD_MULTIPLIED_TOTAL, 0.5)));
        var replacement = Map.of("second", new AttributeMath.Mod(AttributeMath.ADD_MULTIPLIED_TOTAL, 0.5));
        assertEquals(9, GearAttributeMath.afterSwap(4, active, Set.of(), replacement), 1e-9);
        assertEquals(1, active.size());
        assertFalse(active.containsKey("second"));
        assertEquals(1, replacement.size());
    }

    @Test
    void replacementReplacesRemovedIdAndMissingRemovalsAreHarmless() {
        var active = new LinkedHashMap<String, AttributeMath.Mod>();
        active.put("keep", add(2));
        active.put("swap", add(5));
        var replacement = new LinkedHashMap<String, AttributeMath.Mod>();
        replacement.put("swap", add(-1));
        replacement.put("added", add(3));

        assertEquals(5.0, GearAttributeMath.afterSwap(1, active, Set.of("swap", "absent"), replacement), 1e-9);
        assertEquals(2, active.size());
        assertEquals(5.0, active.get("swap").amount(), 1e-9);
        assertFalse(active.containsKey("added"));
        assertEquals(2, replacement.size());

        assertEquals(3.0, GearAttributeMath.afterSwap(3, Map.of(), Set.of("missing"), Map.of()), 1e-9);
        assertEquals(0.0, GearAttributeMath.afterSwap(0, Map.of(), Set.of(), Map.of()), 1e-9);
    }
}
