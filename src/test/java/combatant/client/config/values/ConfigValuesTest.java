/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigValuesTest {

    @Test
    void rgbAndRgbaColorValidationAndTurkishLocaleNormalization() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            RGBColorValue rgb = new RGBColorValue("rgb", "#ZZZZZZ");
            assertEquals("#FFFFFF", rgb.get());
            rgb.set("0x801122cc");
            assertEquals("#1122CC", rgb.get());
            rgb.set("rainbow:#aabbcc");
            assertEquals("RNB#AABBCC", rgb.get());
            assertTrue(rgb.isRainbow());
            rgb.set("invalid");
            assertEquals("#FFFFFF", rgb.get());

            RGBAColorValue rgba = new RGBAColorValue("rgba", "not-a-color");
            assertEquals("#FFFFFFFF", rgba.get());
            rgba.set("#123");
            assertEquals("#FFFFFFFF", rgba.get());
            rgba.set("RGBA#ZZZZZZ");
            assertEquals("#FFFFFFFF", rgba.get());
            rgba.set("RGBA:0x112233aa");
            assertEquals("RGBA#112233AA", rgba.get());
            rgba.set("rainbow#112233");
            assertEquals("RNB#FF112233", rgba.get());
            assertTrue(rgba.isRainbow());

            assertEquals("minecraft:iron_ingot", ItemIdSetValue.normalizeStatic("IRON_INGOT"));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void numberValueRejectsNonFiniteAndFormatsWithRootDecimalSeparator() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);

            NumberValue<Integer> intVal = new NumberValue<>("int", 5, 0, 10);
            assertThrows(IllegalArgumentException.class, () -> intVal.castToType(Double.NaN));
            assertThrows(IllegalArgumentException.class, () -> intVal.castToType(Double.POSITIVE_INFINITY));
            intVal.fromJson(Double.NaN);
            intVal.fromJson(Double.NEGATIVE_INFINITY);
            assertEquals(5, intVal.get());

            NumberValue<Double> dblVal = new NumberValue<>("dbl", 1.25d, 0.0d, 10.0d);
            assertThrows(IllegalArgumentException.class, () -> dblVal.castToType(Double.NaN));
            assertEquals("1.25", dblVal.toDisplay());
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void compositeConfigValuesIncrementRevisionAndNotifyObservers() throws Exception {
        // SetValue
        SetValue setVal = new SetValue("set", Set.of("a"));
        AtomicInteger setEvents = new AtomicInteger();
        try (var ignored = setVal.subscribe(rev -> setEvents.incrementAndGet())) {
            setVal.set(Set.of("b"));
            assertEquals(1L, setVal.revision());
            setVal.fromJson(List.of("c"));
            assertEquals(2L, setVal.revision());
            assertEquals(2, setEvents.get());
        }

        // ItemIdSetValue
        ItemIdSetValue itemSet = new ItemIdSetValue("items", Set.of("stone"));
        AtomicLong itemRev = new AtomicLong();
        try (var ignored = itemSet.subscribe(itemRev::set)) {
            itemSet.fromJson(List.of("dirt"));
            assertEquals(1L, itemSet.revision());
            assertEquals(1L, itemRev.get());
        }

        // ColorListValue: set() must prune overrides BEFORE notifying observers
        ColorListValue colors = new ColorListValue("colors", Set.of("stone", "dirt"), new RGBColorValue("fb", "#FFFFFF"));
        AtomicInteger colorEvents = new AtomicInteger();
        colors.setOverride("stone", "#112233");
        colors.setOverride("dirt", "#445566");
        assertEquals(2L, colors.revision());

        boolean[] sawDirtOverrideDuringCallback = new boolean[1];
        try (var ignored = colors.subscribe(rev -> {
            colorEvents.incrementAndGet();
            sawDirtOverrideDuringCallback[0] = colors.hasOverride("dirt");
        })) {
            colors.set(Set.of("stone"));
            assertFalse(sawDirtOverrideDuringCallback[0], "Overrides must be pruned before observer notification");
            colors.clearOverride("stone");
            colors.setOverride("stone", "#778899");
            colors.clearOverrides();
            colors.fromJson(List.of(Map.of("id", "minecraft:sand", "color", "#AABBCC")));
            assertEquals(5, colorEvents.get());
        }

        // FlagSetValue via BooleanGroupValue
        BooleanGroupValue.Member a = BooleanGroupValue.Member.of("a", true);
        BooleanGroupValue.Member b = BooleanGroupValue.Member.of("b", false);
        BooleanGroupValue boolMap = new BooleanGroupValue("bools", List.of(a, b));
        AtomicInteger boolEvents = new AtomicInteger();
        try (var ignored = boolMap.subscribe(rev -> boolEvents.incrementAndGet())) {
            assertTrue(boolMap.set(b, true).isApplied());
            assertEquals(1L, boolMap.revision());
            boolMap.fromJson("not-a-map");
            assertTrue(boolMap.get(b), "Non-Map JSON must leave effective selection intact");
            assertTrue(boolMap.get(a), "Non-Map JSON must leave FlagSetValue intact");
            assertEquals(1L, boolMap.revision());
            boolMap.fromJson(Map.of("a", false, "b", false));
            assertEquals(2L, boolMap.revision());
            assertEquals(2, boolEvents.get());
            assertThrows(UnsupportedOperationException.class, () -> boolMap.get().states().clear());
            assertTrue(boolMap.set(BooleanGroupValue.Member.of("missing", true), true).isRejected());
            assertFalse(boolMap.get(BooleanGroupValue.Member.of("missing", true)));
            assertEquals(2L, boolMap.revision());
            assertEquals(LoadResult.Status.INVALID, boolMap.fromJson(Map.of("a", "no")).status());
            assertFalse(boolMap.get(a));
            assertEquals(2L, boolMap.revision());
        }

        // ItemCooldownRulesValue
        Map<String, ItemCooldownRulesValue.Rule> defaults = new LinkedHashMap<>();
        defaults.put("golden_apple", new ItemCooldownRulesValue.Rule(
                true, 10, 1, 0,
                ItemCooldownRulesValue.Scope.ALWAYS,
                ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                ItemCooldownRulesValue.UseBlockMode.NONE));
        ItemCooldownRulesValue rules = new ItemCooldownRulesValue("rules", defaults);
        AtomicInteger ruleEvents = new AtomicInteger();
        try (var ignored = rules.subscribe(rev -> ruleEvents.incrementAndGet())) {
            rules.ensureRule("ender_pearl");
            assertEquals(1L, rules.revision());
            rules.putRule("totem_of_undying", ItemCooldownRulesValue.Rule.DEFAULT);
            assertEquals(2L, rules.revision());
            rules.fromJson(List.of("not-a-map"));
            assertTrue(rules.containsRule("totem_of_undying"), "Non-Map JSON must leave ItemCooldownRulesValue intact");
            assertEquals(2L, rules.revision());
            rules.removeRule("totem_of_undying");
            assertEquals(3L, rules.revision());
            rules.fromJson(Map.of("golden_apple", Map.of("enabled", false, "seconds", 20)));
            assertEquals(4L, rules.revision());
            assertEquals(4, ruleEvents.get());
        }
    }
}
