/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.subsystem.VisualConfig;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisualConfigMigrationTest {
    @TempDir
    Path directory;

    @Test
    void legacyMsaaSelectionFallsBackToOffAndStaysOutOfSettings() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            VisualConfig config = VisualConfig.get();
            Map<ConfigValue<?>, Object> originals = snapshot(config);
            try {
                Path file = ConfigPaths.subsystemFile("visual", ".json");
                Files.createDirectories(file.getParent());
                Files.writeString(file, """
                        {
                          "antialiasing3d": "msaa",
                          "msaa3d": "4x",
                          "msaa3dSamples": "4x"
                        }
                        """);

                ConfigSerializer.load(config);

                assertEquals("off", config.getAntialiasing3dMode());
                assertFalse(config.isTaaSelected());
                assertFalse(config.getSettingDefs().stream()
                        .anyMatch(def -> def.id().toLowerCase(Locale.ROOT).contains("msaa")));
                var antialiasing = config.getSettingDefs().stream()
                        .filter(def -> def.id().contains("antialiasing3d"))
                        .findFirst().orElseThrow();
                assertTrue(antialiasing.value() instanceof ModeValue);
                assertEquals(List.of("off", "taa"), ((ModeValue) antialiasing.value()).getOptions());

                Files.writeString(file, "{\"msaa3d\": \"4x\", \"msaa3dSamples\": \"4x\"}");
                ConfigSerializer.load(config);
                assertEquals("off", config.getAntialiasing3dMode());

                Files.writeString(file, "{\"antialiasing3d\": \"taa\"}");
                ConfigSerializer.load(config);
                assertEquals("taa", config.getAntialiasing3dMode());
                assertTrue(config.isTaaRuntimeActive());
            } finally {
                restore(originals);
            }
        }
    }

    private static Map<ConfigValue<?>, Object> snapshot(VisualConfig config) {
        Map<ConfigValue<?>, Object> out = new LinkedHashMap<>();
        List<ConfigValue<?>> values = config.getConfigValues();
        for (ConfigValue<?> value : values) out.put(value, value.get());
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restore(Map<ConfigValue<?>, Object> originals) {
        for (Map.Entry<ConfigValue<?>, Object> entry : originals.entrySet()) {
            ((ConfigValue) entry.getKey()).set(entry.getValue());
        }
    }
}
