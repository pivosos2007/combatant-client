/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.persist.AtomicFileStore;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigJson5SingleParseTest {
    @TempDir
    Path directory;

    private static final class SampleJson5Config implements ConfigObject, ConfigNameProvider {
        final StringValue name = new StringValue("name", "default");
        final BooleanValue enabled = new BooleanValue("enabled", false);

        @Override
        public String getConfigName() {
            return "sample_json5";
        }

        @Override
        public List<ConfigValue<?>> getConfigValues() {
            return List.of(name, enabled);
        }
    }

    private static Path json5File() {
        return ConfigPaths.root().resolve("sample_json5.json5");
    }

    @Test
    void validJson5PrimaryLoadsValues() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            SampleJson5Config config = new SampleJson5Config();
            Path file = json5File();
            Files.createDirectories(file.getParent());
            Files.writeString(file, """
                    {
                      name: 'primary',
                      enabled: true,
                    }
                    """);

            ConfigSerializer.load(config);

            assertEquals("primary", config.name.get());
            assertTrue(config.enabled.get());
        }
    }

    @Test
    void corruptPrimaryRecoversFromJson5BackupAndAppliesValues() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            SampleJson5Config config = new SampleJson5Config();
            Path file = json5File();
            String backupText = """
                    {
                      name: 'from-backup',
                      enabled: true,
                    }
                    """;
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{ broken json5");
            Files.writeString(AtomicFileStore.backupOf(file), backupText);

            ConfigSerializer.load(config);

            assertEquals("from-backup", config.name.get());
            assertTrue(config.enabled.get());
            assertEquals(backupText, Files.readString(file), "recovered backup must be restored as primary");
            try (var files = Files.list(file.getParent())) {
                assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(AtomicFileStore.CORRUPT_INFIX)),
                        "corrupt primary must be quarantined");
            }
        }
    }

    @Test
    void malformedPrimaryWithoutBackupUsesDefaultsAndRewritesFile() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            SampleJson5Config config = new SampleJson5Config();
            Path file = json5File();
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{ broken json5");

            ConfigSerializer.load(config);

            assertEquals("default", config.name.get());
            assertFalse(config.enabled.get());
            assertTrue(Files.isRegularFile(file), "defaults must be saved after malformed config without backup");
            assertTrue(Files.readString(file).contains("name"), "rewritten file must contain default values");
            try (var files = Files.list(file.getParent())) {
                assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(AtomicFileStore.CORRUPT_INFIX)),
                        "corrupt primary must be quarantined");
            }
        }
    }
}
