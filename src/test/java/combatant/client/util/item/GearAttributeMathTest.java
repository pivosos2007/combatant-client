/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.item;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GearAttributeMathTest {
    private static GearAttributeMath.Mod add(double amount) {
        return new GearAttributeMath.Mod(GearAttributeMath.ADD_VALUE, amount);
    }

    @Test
    void swappingPreservesEffectsAndAppliesAllThreeOperationsInVanillaOrder() {
        var active = Map.of("weapon", add(5), "strength", add(3),
                "base_bonus", new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_BASE, 0.5),
                "total_bonus", new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_TOTAL, 0.2));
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
                "haste", new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_TOTAL, 0.2));
        assertEquals(4.8, GearAttributeMath.afterSwap(4, active, Set.of("weapon"), Map.of()), 1e-9);
        assertEquals(1.92, GearAttributeMath.afterSwap(4, active, Set.of("weapon"),
                Map.of("weapon", add(-2.4))), 1e-9);
    }

    @Test
    void totalMultipliersComposeAndInputsRemainUntouched() {
        var active = new LinkedHashMap<>(Map.of("first",
                new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_TOTAL, 0.5)));
        var replacement = Map.of("second",
                new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_TOTAL, 0.5));
        assertEquals(9, GearAttributeMath.afterSwap(4, active, Set.of(), replacement), 1e-9);
        assertEquals(1, active.size());
        assertFalse(active.containsKey("second"));
        assertEquals(1, replacement.size());
    }

    @Test
    void replacementReplacesRemovedIdAndMissingRemovalsAreHarmless() {
        var active = new LinkedHashMap<String, GearAttributeMath.Mod>();
        active.put("keep", add(2));
        active.put("swap", add(5));
        var replacement = new LinkedHashMap<String, GearAttributeMath.Mod>();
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

    @Test
    void computeAppliesOperationsInThreePassesNotInterleavedOrder() {
        List<GearAttributeMath.Mod> modifiers = List.of(
                new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_TOTAL, 0.5),
                new GearAttributeMath.Mod(GearAttributeMath.ADD_VALUE, 2),
                new GearAttributeMath.Mod(GearAttributeMath.ADD_MULTIPLIED_BASE, 1.0)
        );
        // (1 + 2) is the additive base; base multipliers add (3 * 1) and total multipliers scale (6 * 1.5).
        assertEquals(9.0, GearAttributeMath.compute(1.0, modifiers), 1e-9);
    }

    @Test
    void referenceDamageMatchesDefenseProfileFormula() {
        assertEquals(8.0, GearAttributeMath.referenceDamage(10, 0, 0, false), 1e-9);
        assertEquals(10.0, GearAttributeMath.referenceDamage(10, 0, 0, true), 1e-9);
        assertEquals(5.44, GearAttributeMath.referenceDamage(10, 0, 8, false), 1e-9);
        assertEquals(8.4, GearAttributeMath.referenceDamage(10, 0, 4, true), 1e-9);
        assertEquals(1.04, GearAttributeMath.referenceDamage(100, 100, 12, false), 1e-9);
        assertEquals(2.0, GearAttributeMath.referenceDamage(0, 0, 30, false), 1e-9);
    }

    @Test
    void fractionalTooltipsKeepRootLocaleRoundingAndLargeNumberFallback() {
        for (double value : new double[]{-3.125, -0.005, -0.014, 0.005, 0.105, 2.675, 123.40,
                9_999_999_999_999.75, 10_000_000_000_000.125, Double.NaN, Double.POSITIVE_INFINITY}) {
            double rounded = Math.round(value * 100.0) / 100.0;
            String expected = rounded == (long) rounded ? Long.toString((long) rounded)
                    : String.format(Locale.ROOT, "%.2f", rounded).replaceFirst("0+$", "");
            assertEquals(expected, GearAttributeMath.format(value), "value " + value);
        }
    }

    @Test
    void formattingMatchesReferenceTooltipPrecision() {
        assertEquals("5", GearAttributeMath.format(5.0));
        assertEquals("5.26", GearAttributeMath.format(5.256));
        assertEquals("0.13", GearAttributeMath.format(0.125));
        assertEquals("2.5", GearAttributeMath.format(2.50));
        assertEquals("-3", GearAttributeMath.format(-3.0));
        assertEquals("+5.26", GearAttributeMath.signed(5.256, false));
        assertEquals("-6.4%", GearAttributeMath.signed(-6.4, true));
        assertEquals("-0", GearAttributeMath.signed(0.0, false));
    }
}
