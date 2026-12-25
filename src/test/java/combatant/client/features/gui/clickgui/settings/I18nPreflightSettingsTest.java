/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.ConfigTestSupport;
import combatant.client.config.subsystem.VisualConfig;
import combatant.client.config.values.Selection;
import combatant.client.features.module.Module;
import combatant.client.features.module.modules.combat.AutoAttack;
import combatant.client.features.module.modules.combat.KillAura;
import combatant.client.features.module.modules.visuals.PostFX;
import combatant.client.render.engine.text.TextRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for the setting text chains reported by I18n preflight.
 * The language files are read directly so the check does not need a running client.
 */
final class I18nPreflightSettingsTest {

    @TempDir
    Path directory;

    @Test
    void protocolHeuristicSettingsResolveAnnotatedCommonTranslation() throws Exception {
        JsonObject en = language("en_us.json");
        JsonObject ru = language("ru_ru.json");

        KillAura killAura = new KillAura();
        AutoAttack triggerBot = new AutoAttack();
        try {
            for (Module module : List.of(killAura, triggerBot)) {
                Setting protocol = findSetting(ModuleSettings.get(module), "protocol_heuristics");
                assertTrue(protocol.text().metadata().commonKeys().contains("combat.protocol_heuristics"),
                        module.name() + " must resolve @CommonSetting metadata through its real config value");
                assertTrue(protocol.text().translationKeys().contains("setting.common.combat.protocol_heuristics"));
                assertResolves(en, protocol.text().translationKeys(), module.name() + " protocol_heuristics en");
                assertResolves(ru, protocol.text().translationKeys(), module.name() + " protocol_heuristics ru");
                assertEquals("Protocol heuristics",
                        firstResolved(en, protocol.text().translationKeys()));
            }
        } finally {
            detach(killAura);
            detach(triggerBot);
        }
    }

    @Test
    void postFxPresetOptionsResolveInBothLanguages() {
        JsonObject en = language("en_us.json");
        JsonObject ru = language("ru_ru.json");
        PostFX postFX = new PostFX();
        try {
            List<Setting> rows = ModuleSettings.get(postFX);
            assertSettingTranslationsResolve("postfx", rows, en, ru);
            Setting preset = findSetting(rows, "preset");
            for (String option : List.of("Vanilla", "Soft", "Warm", "Cool", "Cinema", "Vibrant", "Custom")) {
                List<String> keys = preset.text().optionTranslationKeys(option);
                assertResolves(en, keys, "postfx preset option " + option + " en");
                assertResolves(ru, keys, "postfx preset option " + option + " ru");
            }
            assertEquals("Cinema", en.get("setting.postfx.preset.option.Cinema").getAsString());
            assertEquals("Vibrant", en.get("setting.postfx.preset.option.Vibrant").getAsString());
            assertFalse(ru.get("setting.postfx.preset.option.Cinema").getAsString().isBlank());
            assertFalse(ru.get("setting.postfx.preset.option.Vibrant").getAsString().isBlank());
        } finally {
            detach(postFX);
        }
    }

    @Test
    void typographyPathSettingsResolveCommonTranslationKeys() throws Exception {
        JsonObject en = language("en_us.json");
        JsonObject ru = language("ru_ru.json");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            VisualConfig visual = VisualConfig.get();
            List<Setting> rows = SettingFactory.fromDefs(visual, visual.getSettingDefs());
            assertSettingTranslationsResolve("main_config", rows, en, ru);

            int pathCount = 0;
            for (Setting row : rows) {
                String name = row.getName();
                String commonKey;
                if ("primaryTextPath".equals(name)) {
                    commonKey = "textPath_primary";
                } else if (name.startsWith("textPath_")) {
                    commonKey = name;
                } else {
                    continue;
                }
                pathCount++;
                assertTrue(row.text().metadata().commonKeys().contains(commonKey),
                        name + " must map to common key " + commonKey);
                assertTrue(row.text().translationKeys().contains("setting.common." + commonKey));
                assertResolves(en, row.text().translationKeys(), name + " en");
                assertResolves(ru, row.text().translationKeys(), name + " ru");
            }
            assertEquals(1 + TextRole.values().length, pathCount);
        }
    }

    private static void assertSettingTranslationsResolve(String scope, List<Setting> rows, JsonObject en, JsonObject ru) {
        for (Setting row : rows) {
            if (row.text().isNameI18nEnabled()) {
                assertResolves(en, row.text().translationKeys(), scope + "/" + row.getName() + " en");
                assertResolves(ru, row.text().translationKeys(), scope + "/" + row.getName() + " ru");
            }
            if (!row.text().isOptionsI18nEnabled()) continue;
            if (!(row.getConfigValue() instanceof Selection<?> selection)) continue;
            for (Selection.Option<?> option : selection.options()) {
                List<String> keys = row.text().optionTranslationKeys(option.id());
                assertResolves(en, keys, scope + "/" + row.getName() + "." + option.id() + " en");
                assertResolves(ru, keys, scope + "/" + row.getName() + "." + option.id() + " ru");
            }
        }
    }

    private static void assertResolves(JsonObject language, List<String> keys, String context) {
        assertNotNull(firstResolved(language, keys), () -> context + " has unresolved translation chain: " + keys);
    }

    private static String firstResolved(JsonObject language, List<String> keys) {
        if (keys == null) return null;
        for (String key : keys) {
            if (key == null || !language.has(key)) continue;
            JsonElement element = language.get(key);
            if (element == null || !element.isJsonPrimitive()) continue;
            String value = element.getAsString();
            if (!value.isBlank() && !value.equals(key)) return value;
        }
        return null;
    }

    private static Setting findSetting(List<Setting> rows, String name) {
        return rows.stream()
                .filter(setting -> name.equals(setting.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing setting row: " + name));
    }

    private static void detach(Module module) {
        for (var bind : module.getActionBinds()) bind.detach();
        module.toggleBind().detach();
    }

    private static JsonObject language(String file) {
        try {
            return JsonParser.parseString(Files.readString(
                    Path.of("src/main/resources/assets/combatant/lang", file), StandardCharsets.UTF_8
            )).getAsJsonObject();
        } catch (Exception failure) {
            throw new IllegalStateException("Failed to read language file " + file, failure);
        }
    }
}
