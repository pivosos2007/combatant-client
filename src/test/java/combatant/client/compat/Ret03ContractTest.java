/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat;

import combatant.client.compat.geardiff.GearDiffOptions;
import combatant.client.config.ConfigTestSupport;
import combatant.client.config.SettingDef;
import combatant.client.config.subsystem.FoodConfig;
import combatant.client.config.subsystem.GearDiffSettings;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.food.FoodDisplay;
import combatant.client.features.gui.clickgui.layout.screen.settings.subsystem.FoodSettingsContributor;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class Ret03ContractTest {
    @TempDir
    Path directory;

    @Test
    void foodGateAndSettingsRemainCombatantOwned() throws Exception {
        ClientRuntime.markActive("Ret03ContractTest setup");
        FailureIsolation.clearSession();
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            FoodConfig config = FoodConfig.get();
            FoodSettingsContributor settings = new FoodSettingsContributor();
            assertEquals("food", settings.id());
            assertEquals("clickgui.settings.main.food", settings.titleKey());
            assertEquals("Food", settings.fallbackTitle());
            assertEquals(config, settings.owner());
            assertEquals("food", config.getConfigName());
            assertEquals("appleskin_config", config.name());
            List<SettingDef> defs = config.getSettingDefs();
            assertSame(defs, config.getSettingDefs());
            Map<String, Object> original = snapshot(defs);
            try {
                assertTrue(FoodDisplay.isEnabled());
                assertTrue(FoodDisplay.showVanillaHud());
                assertTrue(FoodDisplay.showDebugInfo());
                assertTrue(config.showFoodValuesInTooltip());
                assertTrue(config.showFoodValuesInTooltipAlways());
                assertTrue(config.showSaturationHudOverlay());
                assertTrue(config.showFoodValuesHudOverlay());
                assertTrue(config.showFoodValuesHudOverlayWhenOffhand());
                assertTrue(config.showFoodExhaustionHudUnderlay());
                assertTrue(config.showFoodHealthHudOverlay());
                assertTrue(config.showVanillaAnimationsOverlay());
                assertEquals(0.65f, config.maxHudOverlayFlashAlpha(), 1e-6f);

                setValue(defs, "enabled", false);
                assertFalse(FoodDisplay.isEnabled());
                assertFalse(FoodDisplay.showVanillaHud());
                assertFalse(FoodDisplay.showDebugInfo());
                setValue(defs, "enabled", true);
                setValue(defs, "vanilla_hud", false);
                assertTrue(FoodDisplay.isEnabled());
                assertFalse(FoodDisplay.showVanillaHud());
                setValue(defs, "debug_info", false);
                assertFalse(FoodDisplay.showDebugInfo());

                setValue(defs, "showFoodValuesInTooltip", false);
                setValue(defs, "showSaturationHudOverlay", false);
                setValue(defs, "maxHudOverlayFlashAlpha", 0.25f);
                assertFalse(config.showFoodValuesInTooltip());
                assertFalse(config.showSaturationHudOverlay());
                assertEquals(0.25f, config.maxHudOverlayFlashAlpha(), 1e-6f);

                ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
                assertFalse(FoodDisplay.isEnabled());
                assertFalse(FoodDisplay.showVanillaHud());
                assertFalse(FoodDisplay.showDebugInfo());
            } finally {
                restore(defs, original);
                ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
                FailureIsolation.clearSession();
            }
        }
    }

    @Test
    void gearDiffSettingsExposeAllOptionsAndRuntimeGate() throws Exception {
        ClientRuntime.markActive("Ret03ContractTest setup");
        FailureIsolation.clearSession();
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            GearDiffSettings settings = GearDiffSettings.get();
            List<SettingDef> defs = settings.getSettingDefs();
            assertSame(defs, settings.getSettingDefs());
            Map<String, Object> original = snapshot(defs);
            try {
                GearDiffOptions defaults = settings.options();
                assertTrue(defaults.enabled());
                assertFalse(defaults.requireShift());
                assertTrue(defaults.compareWithEmptySlot());
                assertTrue(defaults.showTotals());
                assertTrue(defaults.showDamagePerSecond());
                assertTrue(defaults.showAttackCooldown());
                assertTrue(defaults.showMiningProfile());
                assertTrue(defaults.showDefenseProfile());
                assertTrue(defaults.showDurability());
                assertTrue(defaults.showEnchantments());
                assertFalse(defaults.hideUnchanged());
                assertEquals(List.of("enabled", "requireShift", "compareWithEmptySlot", "showTotals",
                                "showDamagePerSecond", "showAttackCooldown", "showMiningProfile",
                                "showDefenseProfile", "showDurability", "showEnchantments", "hideUnchanged"),
                        defs.stream().map(SettingDef::id).toList());

                setValue(defs, "requireShift", true);
                setValue(defs, "showTotals", false);
                setValue(defs, "hideUnchanged", true);
                GearDiffOptions mapped = settings.options();
                assertTrue(mapped.enabled());
                assertTrue(mapped.requireShift());
                assertFalse(mapped.showTotals());
                assertTrue(mapped.hideUnchanged());

                ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
                GearDiffOptions gated = settings.options();
                assertFalse(gated.enabled());
                assertTrue(gated.requireShift());
                assertFalse(gated.showTotals());
                assertTrue(gated.hideUnchanged());
            } finally {
                restore(defs, original);
                ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
                FailureIsolation.clearSession();
            }
        }
    }

    @Test
    void retiredAppleSkinAndGearDiffModClassesAreAbsent() {
        for (String name : List.of(
                "com.fnt.geardiff.AttributeMath",
                "com.fnt.geardiff.GearDiffConfig",
                "squeek.appleskin.ModConfig",
                "squeek.appleskin.client.HUDOverlayHandler",
                "squeek.appleskin.client.TooltipOverlayHandler")) {
            org.junit.jupiter.api.Assertions.assertThrows(ClassNotFoundException.class, () -> Class.forName(name), name);
        }
    }

    private static Map<String, Object> snapshot(List<SettingDef> defs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (SettingDef def : defs) {
            if (def.value() != null) out.put(def.id(), def.value().get());
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void setValue(List<SettingDef> defs, String id, Object value) {
        SettingDef def = defs.stream().filter(candidate -> id.equals(candidate.id())).findFirst().orElseThrow();
        ConfigValue<Object> configValue = (ConfigValue<Object>) def.value();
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
