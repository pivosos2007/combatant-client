/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.values.Selection;
import combatant.client.features.module.Module;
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
            JsonObject en = language("en_us.json");
            JsonObject ru = language("ru_ru.json");
            SettingDef mode = find(module, "glow_animation");
            assertTrue(mode.value() instanceof Selection<?>);
            for (String option : List.of("pulse_wave", "cosmos", "neon_glow", "rainbow_wave", "cyber_grid", "clean")) {
                assertNotNull(firstResolved(en, optionKeys(module, "glow_animation", option)), option + " en");
                assertNotNull(firstResolved(ru, optionKeys(module, "glow_animation", option)), option + " ru");
            }
            for (String name : List.of("glow_pulse_width", "glow_distortion", "glow_chromatic")) {
                find(module, name);
                assertNotNull(firstResolved(en, nameKeys(module, name)), name + " en");
                assertNotNull(firstResolved(ru, nameKeys(module, name)), name + " ru");
            }
            SettingTextMetadata metadata = module.settingOwner().textMetadata(mode.value());
            assertTrue(metadata == null || metadata.optionsEnabled());
            assertTrue(nameKeys(module, "glow_animation").stream().anyMatch(en::has));
        } finally {
            for (var bind : module.getActionBinds()) bind.detach();
            module.toggleBind().detach();
        }
    }

    private static SettingDef find(Module module, String name) {
        return module.getSettingDefs().stream()
                .filter(setting -> name.equals(setting.id()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing setting declaration: " + name));
    }

    private static List<String> nameKeys(Module module, String id) {
        return List.of("setting." + module.name() + "." + id);
    }

    private static List<String> optionKeys(Module module, String id, String option) {
        return List.of("setting." + module.name() + "." + id + ".option." + option);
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
