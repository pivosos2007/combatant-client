/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.food;

import combatant.client.config.ConfigTestSupport;
import combatant.client.config.SettingDef;
import combatant.client.config.subsystem.FoodConfig;
import combatant.client.config.values.ConfigValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodOptionsTest {
    @TempDir
    Path directory;

    @Test
    void tooltipOptionAndAlwaysAndShiftCombineWithMasterSwitch() {
        for (boolean master : new boolean[]{false, true}) {
            for (boolean always : new boolean[]{false, true}) {
                for (boolean shift : new boolean[]{false, true}) {
                    boolean expected = master && (always || shift);
                    assertEquals(expected,
                            FoodTooltipOverlay.shouldShowTooltipValues(master, always, shift),
                            "master=" + master + ", always=" + always + ", shift=" + shift);
                }
            }
        }
        assertFalse(FoodTooltipOverlay.shouldShowTooltipValues(false, true, true),
                "Always must not bypass a disabled tooltip master switch");
        assertTrue(FoodTooltipOverlay.shouldShowTooltipValues(true, false, true));
        assertTrue(FoodTooltipOverlay.shouldShowTooltipValues(true, true, false));
    }

    @Test
    void unavailableChildOptionsAreHiddenByActiveParents() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            FoodConfig config = FoodConfig.get();
            List<SettingDef> defs = config.getSettingDefs();
            Map<String, Object> original = snapshot(defs);
            try {
                set(defs, "enabled", false);
                assertTrue(visible(defs, "enabled"));
                for (String id : List.of("vanilla_hud", "debug_info", "showFoodValuesInTooltip",
                        "showFoodValuesInTooltipAlways", "showSaturationHudOverlay",
                        "showFoodValuesHudOverlay", "showFoodValuesHudOverlayWhenOffhand",
                        "showFoodExhaustionHudUnderlay", "showFoodHealthHudOverlay",
                        "showVanillaAnimationsOverlay", "maxHudOverlayFlashAlpha")) {
                    assertFalse(visible(defs, id), "child visible while disabled: " + id);
                }

                set(defs, "enabled", true);
                set(defs, "vanilla_hud", false);
                assertTrue(visible(defs, "showFoodValuesInTooltip"));
                assertTrue(visible(defs, "debug_info"));
                for (String id : List.of("showSaturationHudOverlay", "showFoodValuesHudOverlay",
                        "showFoodValuesHudOverlayWhenOffhand", "showFoodExhaustionHudUnderlay",
                        "showFoodHealthHudOverlay", "showVanillaAnimationsOverlay",
                        "maxHudOverlayFlashAlpha")) {
                    assertFalse(visible(defs, id), "HUD child visible while vanilla_hud is off: " + id);
                }

                set(defs, "vanilla_hud", true);
                set(defs, "showFoodValuesInTooltip", false);
                assertFalse(visible(defs, "showFoodValuesInTooltipAlways"));
                assertTrue(visible(defs, "showFoodValuesInTooltip"));
                set(defs, "showFoodValuesInTooltip", true);
                assertTrue(visible(defs, "showFoodValuesInTooltipAlways"));

                set(defs, "showSaturationHudOverlay", false);
                set(defs, "showFoodValuesHudOverlay", false);
                set(defs, "showFoodHealthHudOverlay", false);
                assertFalse(visible(defs, "showFoodValuesHudOverlayWhenOffhand"));
                assertFalse(visible(defs, "showVanillaAnimationsOverlay"));
                assertFalse(visible(defs, "maxHudOverlayFlashAlpha"));
                assertTrue(visible(defs, "showFoodExhaustionHudUnderlay"));

                set(defs, "showSaturationHudOverlay", true);
                assertTrue(visible(defs, "showVanillaAnimationsOverlay"));
                assertFalse(visible(defs, "maxHudOverlayFlashAlpha"));
                assertFalse(visible(defs, "showFoodValuesHudOverlayWhenOffhand"));

                set(defs, "showFoodHealthHudOverlay", true);
                assertTrue(visible(defs, "maxHudOverlayFlashAlpha"));
                assertTrue(visible(defs, "showFoodValuesHudOverlayWhenOffhand"));
            } finally {
                restore(defs, original);
            }
        }
    }

    @Test
    void hudOverlayOptionsControlDrawDecisionsAndCalculatedValues() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            FoodConfig config = FoodConfig.get();
            List<SettingDef> defs = config.getSettingDefs();
            Map<String, Object> original = snapshot(defs);
            try {
                assertTrue(FoodHudOverlay.shouldRenderAnyOverlays(config));
                assertTrue(FoodHudOverlay.shouldDrawSaturationOverlay(config));
                assertTrue(FoodHudOverlay.shouldDrawFoodValuesOverlay(config));
                assertTrue(FoodHudOverlay.shouldDrawExhaustionUnderlay(config, 2.0f));
                assertFalse(FoodHudOverlay.shouldDrawExhaustionUnderlay(config, 0.0f));

                set(defs, "showFoodExhaustionHudUnderlay", false);
                assertFalse(FoodHudOverlay.shouldDrawExhaustionUnderlay(config, 2.0f));
                set(defs, "showSaturationHudOverlay", false);
                assertFalse(FoodHudOverlay.shouldDrawSaturationOverlay(config));
                set(defs, "showFoodValuesHudOverlay", false);
                assertFalse(FoodHudOverlay.shouldDrawFoodValuesOverlay(config));
                assertTrue(FoodHudOverlay.shouldRenderAnyOverlays(config));
                set(defs, "showFoodHealthHudOverlay", false);
                assertFalse(FoodHudOverlay.shouldRenderAnyOverlays(config));

                set(defs, "showFoodHealthHudOverlay", true);
                assertTrue(FoodHudOverlay.shouldRenderAnyOverlays(config));
                assertTrue(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 10, false, false, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, false, false, 10, false, false, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, true, 10, false, false, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 18, false, false, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 10, true, false, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 10, false, true, false));
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 10, false, false, true));
                set(defs, "showFoodHealthHudOverlay", false);
                assertFalse(FoodHudOverlay.shouldShowEstimatedHealth(
                        config, true, false, 10, false, false, false));

                set(defs, "showFoodHealthHudOverlay", true);
                set(defs, "showFoodValuesHudOverlayWhenOffhand", false);
                assertFalse(FoodHudOverlay.shouldUseOffhand(config, false));
                assertFalse(FoodHudOverlay.shouldUseOffhand(config, true));
                set(defs, "showFoodValuesHudOverlayWhenOffhand", true);
                assertFalse(FoodHudOverlay.shouldUseOffhand(config, true));
                assertTrue(FoodHudOverlay.shouldUseOffhand(config, false));

                set(defs, "showVanillaAnimationsOverlay", false);
                assertFalse(FoodHudOverlay.shouldAnimateFood(
                        config.showVanillaAnimationsOverlay(), 0.0f, 10, 0));
                assertFalse(FoodHudOverlay.shouldAnimateHealth(
                        config.showVanillaAnimationsOverlay(), 4.0f));
                set(defs, "showVanillaAnimationsOverlay", true);
                assertTrue(FoodHudOverlay.shouldAnimateFood(
                        config.showVanillaAnimationsOverlay(), 0.0f, 10, 0));
                assertFalse(FoodHudOverlay.shouldAnimateFood(
                        config.showVanillaAnimationsOverlay(), 0.0f, 10, 1));
                assertFalse(FoodHudOverlay.shouldAnimateFood(
                        config.showVanillaAnimationsOverlay(), 1.0f, 10, 0));
                assertTrue(FoodHudOverlay.shouldAnimateHealth(
                        config.showVanillaAnimationsOverlay(), 4.0f));
                assertFalse(FoodHudOverlay.shouldAnimateHealth(
                        config.showVanillaAnimationsOverlay(), 5.0f));

                assertEquals(0.0f, FoodHudOverlay.scaledFlashAlpha(0.5f, 0.0f), 1.0e-6f);
                assertEquals(0.325f, FoodHudOverlay.scaledFlashAlpha(
                        0.5f, config.maxHudOverlayFlashAlpha()), 1.0e-6f);
                set(defs, "maxHudOverlayFlashAlpha", 1.0f);
                assertEquals(0.5f, FoodHudOverlay.scaledFlashAlpha(
                        0.5f, config.maxHudOverlayFlashAlpha()), 1.0e-6f);
                assertEquals(1.0f, FoodHudOverlay.scaledFlashAlpha(
                        2.0f, config.maxHudOverlayFlashAlpha()), 1.0e-6f);
                assertEquals(0.0f, FoodHudOverlay.scaledFlashAlpha(
                        -1.0f, config.maxHudOverlayFlashAlpha()), 1.0e-6f);
                set(defs, "maxHudOverlayFlashAlpha", 0.0f);
                assertEquals(0.0f, FoodHudOverlay.scaledFlashAlpha(
                        0.5f, config.maxHudOverlayFlashAlpha()), 1.0e-6f);
            } finally {
                restore(defs, original);
            }
        }
    }

    private static SettingDef def(List<SettingDef> defs, String id) {
        return defs.stream().filter(candidate -> id.equals(candidate.id())).findFirst().orElseThrow();
    }

    private static boolean visible(List<SettingDef> defs, String id) {
        return def(defs, id).value().isVisible();
    }

    private static Map<String, Object> snapshot(List<SettingDef> defs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (SettingDef def : defs) {
            if (def.value() != null) out.put(def.id(), def.value().get());
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void set(List<SettingDef> defs, String id, Object value) {
        ConfigValue<Object> configValue = (ConfigValue<Object>) def(defs, id).value();
        assertTrue(configValue.set(value).isApplied(), id);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restore(List<SettingDef> defs, Map<String, Object> originals) {
        for (SettingDef def : defs) {
            if (def.value() == null || !originals.containsKey(def.id())) continue;
            ConfigValue value = def.value();
            value.set(originals.get(def.id()));
        }
    }
}
