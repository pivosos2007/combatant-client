/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.features.gui.clickgui.settings.ModuleSettings;
import combatant.client.features.gui.clickgui.settings.Setting;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlockHighlightModesTest {
    @Test
    void astolfoModesAndNewSettingsResolveInBothLanguages() throws Exception {
        BlockHighlight module = new BlockHighlight();
        try {
            List<Setting> rows = ModuleSettings.get(module);
            Setting mode = find(rows, "glow_animation");
            JsonObject en = language("en_us.json");
            JsonObject ru = language("ru_ru.json");
            for (String option : List.of("pulse_wave", "cosmos", "neon_glow", "rainbow_wave", "cyber_grid", "clean")) {
                assertNotNull(firstResolved(en, mode.text().optionTranslationKeys(option)), option + " en");
                assertNotNull(firstResolved(ru, mode.text().optionTranslationKeys(option)), option + " ru");
            }
            assertNotNull(find(rows, "glow_pulse_width"));
            assertNotNull(find(rows, "glow_distortion"));
            assertNotNull(find(rows, "glow_chromatic"));
            for (String name : List.of("glow_pulse_width", "glow_distortion", "glow_chromatic")) {
                Setting row = find(rows, name);
                assertNotNull(firstResolved(en, row.text().translationKeys()), name + " en");
                assertNotNull(firstResolved(ru, row.text().translationKeys()), name + " ru");
            }
            assertTrue(mode.text().translationKeys().stream().anyMatch(en::has));
        } finally {
            for (var bind : module.getActionBinds()) bind.detach();
            module.toggleBind().detach();
        }
    }

    private static Setting find(List<Setting> rows, String name) {
        return rows.stream()
                .filter(setting -> name.equals(setting.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing setting row: " + name));
    }

    private static String firstResolved(JsonObject language, List<String> keys) {
        if (keys == null) return null;
        for (String key : keys) {
            if (key == null || !language.has(key)) continue;
            var element = language.get(key);
            if (element == null || !element.isJsonPrimitive()) continue;
            String value = element.getAsString();
            if (!value.isBlank() && !value.equals(key)) return value;
        }
        return null;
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
