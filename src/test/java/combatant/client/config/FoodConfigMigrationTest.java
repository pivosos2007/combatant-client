/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.persist.AtomicFileStore;
import combatant.client.config.subsystem.FoodConfig;
import combatant.client.config.values.ConfigValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodConfigMigrationTest {
    @TempDir
    Path directory;

    @Test
    void currentFoodPathLoadsLegacyAppleSkinOnlyWhenFoodFileIsMissingAndNeverDeletesIt() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            FoodConfig config = FoodConfig.get();
            List<SettingDef> defs = config.getSettingDefs();
            Map<String, Object> original = snapshot(defs);
            try {
                assertEquals("food", config.getConfigName());
                assertEquals("appleskin_config", config.name());

                Path current = ConfigPaths.subsystemFile("food", ".json");
                Path legacy = ConfigPaths.subsystemFile("appleskin", ".json");
                Files.createDirectories(legacy.getParent());

                String legacyText = """
                        {
                          "enabled": false,
                          "vanilla_hud": false,
                          "debug_info": false,
                          "showFoodValuesInTooltip": false,
                          "showFoodValuesInTooltipAlways": false,
                          "showSaturationHudOverlay": false,
                          "showFoodValuesHudOverlay": false,
                          "showFoodValuesHudOverlayWhenOffhand": false,
                          "showFoodExhaustionHudUnderlay": false,
                          "showFoodHealthHudOverlay": false,
                          "showVanillaAnimationsOverlay": false,
                          "maxHudOverlayFlashAlpha": 0.25
                        }
                        """;
                Files.writeString(legacy, legacyText);
                ConfigSerializer.load(config);

                assertFalse(config.enabled());
                assertFalse(config.vanillaHud());
                assertFalse(config.debugInfo());
                assertFalse(config.showFoodValuesInTooltip());
                assertFalse(config.showFoodValuesInTooltipAlways());
                assertFalse(config.showSaturationHudOverlay());
                assertFalse(config.showFoodValuesHudOverlay());
                assertFalse(config.showFoodValuesHudOverlayWhenOffhand());
                assertFalse(config.showFoodExhaustionHudUnderlay());
                assertFalse(config.showFoodHealthHudOverlay());
                assertFalse(config.showVanillaAnimationsOverlay());
                assertEquals(0.25f, config.maxHudOverlayFlashAlpha(), 1.0e-6f);
                assertTrue(Files.isRegularFile(current), "legacy load must write the new food config");
                assertEquals(legacyText, Files.readString(legacy), "legacy user file must remain untouched");
                JsonObject migrated = JsonParser.parseString(Files.readString(current)).getAsJsonObject();
                assertFalse(migrated.get("enabled").getAsBoolean());
                assertEquals(0.25f, migrated.get("maxHudOverlayFlashAlpha").getAsFloat(), 1.0e-6f);

                JsonObject newFile = migrated.deepCopy();
                newFile.addProperty("enabled", true);
                newFile.addProperty("vanilla_hud", true);
                newFile.addProperty("debug_info", true);
                newFile.addProperty("maxHudOverlayFlashAlpha", 0.9f);
                String newText = newFile.toString();
                Files.writeString(current, newText);
                ConfigSerializer.load(config);
                assertTrue(config.enabled());
                assertTrue(config.vanillaHud());
                assertTrue(config.debugInfo());
                assertEquals(0.9f, config.maxHudOverlayFlashAlpha(), 1.0e-6f);

                String changedLegacy = legacyText
                        .replace("\"enabled\": false", "\"enabled\": true")
                        .replace("\"debug_info\": false", "\"debug_info\": true")
                        .replace("0.25", "0.35");
                Files.writeString(legacy, changedLegacy);
                ConfigSerializer.load(config);
                assertTrue(config.enabled(), "new food file takes priority over legacy");
                assertTrue(config.debugInfo(), "new food file takes priority over legacy");
                assertEquals(0.9f, config.maxHudOverlayFlashAlpha(), 1.0e-6f);
                assertEquals(changedLegacy, Files.readString(legacy), "legacy file is never rewritten");

                Files.deleteIfExists(current);
                Files.deleteIfExists(AtomicFileStore.backupOf(current));
                ConfigSerializer.load(config);
                assertTrue(config.enabled());
                assertTrue(config.debugInfo());
                assertEquals(0.35f, config.maxHudOverlayFlashAlpha(), 1.0e-6f,
                        "legacy file is read again only after the current food file is gone");
                assertTrue(Files.isRegularFile(current), "fallback migrates into the current food file");
                assertEquals(changedLegacy, Files.readString(legacy));
            } finally {
                restore(defs, original);
            }
        }
    }

    @Test
    void corruptCurrentFoodFileDoesNotFallBackToLegacy() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            FoodConfig config = FoodConfig.get();
            List<SettingDef> defs = config.getSettingDefs();
            Map<String, Object> original = snapshot(defs);
            try {
                Path current = ConfigPaths.subsystemFile("food", ".json");
                Path legacy = ConfigPaths.subsystemFile("appleskin", ".json");
                Files.createDirectories(legacy.getParent());
                Files.writeString(legacy, "{\"enabled\": false, \"debug_info\": false}");
                Files.writeString(current, "{broken");
                ConfigSerializer.load(config);
                assertTrue(config.enabled(), "existing current file blocks legacy fallback");
                assertTrue(config.debugInfo(), "legacy values must not load over an existing current file");
                assertTrue(Files.readString(legacy).contains("\"enabled\": false"));
            } finally {
                restore(defs, original);
            }
        }
    }

    private static Map<String, Object> snapshot(List<SettingDef> defs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (SettingDef def : defs) {
            if (def.value() != null) out.put(def.id(), def.value().get());
        }
        return out;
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
