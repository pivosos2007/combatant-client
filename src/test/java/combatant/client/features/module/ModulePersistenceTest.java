/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.ConfigTestSupport;
import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ModeValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModulePersistenceTest {
    @TempDir
    Path temporary;

    @ModuleInfo(id = "test_persistence_module", displayName = "Test Persistence", category = ModuleCategory.MISC)
    private static final class PersistenceModule extends Module implements LegacyConfigMigration {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_persistence_flag", false);
        private final AtomicBoolean hookCalled = new AtomicBoolean();

        @Override
        public void migrateLegacyConfig(Object legacyJson) {
            hookCalled.set(true);
            assertTrue(flag.get(), "base legacy migration must run before the module hook");
        }
    }

    private enum LegacyGroupFlag implements FlagSetValue.Flag {
        ALPHA(true), BETA(false);

        private final boolean defaultEnabled;

        LegacyGroupFlag(boolean defaultEnabled) {
            this.defaultEnabled = defaultEnabled;
        }

        @Override
        public String settingId() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Override
        public boolean defaultEnabled() {
            return defaultEnabled;
        }
    }

    @ModuleInfo(id = "test_persistence_outcomes", displayName = "Test Persistence Outcomes",
            category = ModuleCategory.MISC)
    private static final class LegacyOutcomeModule extends Module {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_persistence_flag", false);
        @SettingId("mode") private final ModeValue mode = new ModeValue("test_persistence_mode", "A", "A", "B");
        @SettingId("group") private final FlagSetValue<LegacyGroupFlag> group =
                new FlagSetValue<>("test_persistence_group", List.of(LegacyGroupFlag.values()));
        int enableCount;

        @Override
        public void onEnable() {
            enableCount++;
        }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModulePersistenceTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModulePersistenceTest cleanup");
    }

    @Test
    void legacyMigrationAppliesAliasesAndRunsModuleHook() {
        PersistenceModule module = new PersistenceModule();
        try {
            ModulePersistence.LegacySettingsResult outcome = ModulePersistence.applyLegacySettings(module, Map.of(
                    "flag", true,
                    "show_in_active_modules", false,
                    "bind", "R"
            ));
            assertTrue(outcome.migrated());
            assertFalse(outcome.rejected());
            assertTrue(module.getConfigValue("test_persistence_flag") instanceof BooleanValue value && value.get());
            assertFalse(module.isShownInModuleList());
            assertEquals("R", module.toggleBind().serialized());
            assertTrue(module.hookCalled.get());
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }

    @Test
    void legacyMigrationReportsAcceptedAndRejectedOutcomesForAllFieldKinds() {
        LegacyOutcomeModule module = new LegacyOutcomeModule();
        try {
            Map<String, Object> acceptedValues = Map.of(
                    "show_in_module_list", false,
                    "bind", "R",
                    "flag", true,
                    "mode", "B",
                    "group", Map.of("alpha", false, "beta", true));
            ModulePersistence.LegacySettingsResult accepted =
                    ModulePersistence.applyLegacySettings(module, acceptedValues);
            assertTrue(accepted.migrated());
            assertFalse(accepted.rejected());
            assertFalse(module.isShownInModuleList());
            assertEquals("R", module.toggleBind().serialized());
            assertEquals(Boolean.TRUE, module.flag.get());
            assertEquals("B", module.mode.get());
            assertFalse(module.group.get(LegacyGroupFlag.ALPHA));
            assertTrue(module.group.get(LegacyGroupFlag.BETA));

            ModulePersistence.LegacySettingsResult repeated =
                    ModulePersistence.applyLegacySettings(module, acceptedValues);
            assertTrue(repeated.migrated());
            assertFalse(repeated.rejected());

            ModulePersistence.LegacySettingsResult showRejected = ModulePersistence.applyLegacySettings(module,
                    Map.of("show_in_module_list", "yes"));
            assertFalse(showRejected.migrated());
            assertTrue(showRejected.rejected());
            assertFalse(module.isShownInModuleList());

            ModulePersistence.LegacySettingsResult bindRejected = ModulePersistence.applyLegacySettings(module,
                    Map.of("bind", 17));
            assertFalse(bindRejected.migrated());
            assertTrue(bindRejected.rejected());
            assertEquals("R", module.toggleBind().serialized());

            ModulePersistence.LegacySettingsResult groupRejected = ModulePersistence.applyLegacySettings(module,
                    Map.of("group", Map.of("alpha", "not-a-boolean")));
            assertFalse(groupRejected.migrated());
            assertTrue(groupRejected.rejected());
            assertFalse(module.group.get(LegacyGroupFlag.ALPHA));
            assertTrue(module.group.get(LegacyGroupFlag.BETA));

            ModulePersistence.LegacySettingsResult modeRejected = ModulePersistence.applyLegacySettings(module,
                    Map.of("mode", "UNKNOWN_MODE"));
            assertFalse(modeRejected.migrated());
            assertTrue(modeRejected.rejected());
            assertEquals("B", module.mode.get());

            ModulePersistence.LegacySettingsResult unknown = ModulePersistence.applyLegacySettings(module,
                    Map.of("unknown_key", true));
            assertFalse(unknown.migrated());
            assertFalse(unknown.rejected());
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }

    @Test
    void acceptedLegacyJsonMigratesOnceAndCanonicalFileReloadsWithoutRewrite() throws Exception {
        Path root = temporary.resolve("combatant");
        Path file = moduleFile(root, "test_persistence_outcomes");
        String legacyJson = """
                {
                  "settings": {
                    "flag": true,
                    "mode": "B",
                    "group": {"alpha": false, "beta": true},
                    "bind": "R",
                    "show_in_module_list": false
                  },
                  "enabled": true,
                  "activation_source": "manual"
                }
                """;
        Files.createDirectories(file.getParent());
        Files.writeString(file, legacyJson);
        byte[] original = Files.readAllBytes(file);
        LegacyOutcomeModule module = new LegacyOutcomeModule();
        LegacyOutcomeModule reloaded = null;
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root)) {
            ModulePersistence.loadStartupSettings(new Module[]{module});
            assertTrue(module.flag.get());
            assertEquals("B", module.mode.get());
            assertFalse(module.group.get(LegacyGroupFlag.ALPHA));
            assertTrue(module.group.get(LegacyGroupFlag.BETA));
            assertEquals("R", module.toggleBind().serialized());
            assertFalse(module.isShownInModuleList());
            assertArrayEquals(original, Files.readAllBytes(file), "migration save is deferred until flush");

            ConfigSerializer.flushPending();
            byte[] migrated = Files.readAllBytes(file);
            JsonObject canonical = JsonParser.parseString(new String(migrated)).getAsJsonObject();
            assertFalse(canonical.has("settings"));
            assertTrue(canonical.get("test_persistence_flag").getAsBoolean());
            assertEquals("B", canonical.get("test_persistence_mode").getAsString());
            assertFalse(canonical.getAsJsonObject("test_persistence_group").get("alpha").getAsBoolean());
            assertTrue(canonical.getAsJsonObject("test_persistence_group").get("beta").getAsBoolean());
            assertEquals("R", canonical.get("bind").getAsString());
            assertFalse(canonical.get("show_in_module_list").getAsBoolean());
            assertTrue(Files.isRegularFile(file.resolveSibling(file.getFileName() + ".bak")));
            FileTime migratedModified = Files.getLastModifiedTime(file);

            reloaded = new LegacyOutcomeModule();
            ModulePersistence.loadStartupSettings(new Module[]{reloaded});
            assertTrue(reloaded.flag.get());
            assertEquals("B", reloaded.mode.get());
            assertFalse(reloaded.group.get(LegacyGroupFlag.ALPHA));
            assertTrue(reloaded.group.get(LegacyGroupFlag.BETA));
            assertEquals("R", reloaded.toggleBind().serialized());
            assertFalse(reloaded.isShownInModuleList());
            ConfigSerializer.flushPending();
            assertArrayEquals(migrated, Files.readAllBytes(file));
            assertEquals(migratedModified, Files.getLastModifiedTime(file));
        } finally {
            cleanup(reloaded);
            cleanup(module);
        }
    }

    @Test
    void rejectedLegacyKeyBesideGoodKeyBlocksRewriteAndManualLoadKeepsCurrentValues() throws Exception {
        Path root = temporary.resolve("combatant");
        Path file = moduleFile(root, "test_persistence_outcomes");
        String legacyJson = """
                {
                  "settings": {
                    "flag": true,
                    "mode": "UNKNOWN_MODE",
                    "group": {"alpha": "bad"},
                    "bind": 42,
                    "show_in_module_list": "yes"
                  },
                  "show_in_active_modules": false,
                  "enabled": true,
                  "activation_source": "manual"
                }
                """;
        Files.createDirectories(file.getParent());
        Files.writeString(file, legacyJson);
        byte[] original = Files.readAllBytes(file);
        LegacyOutcomeModule module = new LegacyOutcomeModule();
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root)) {
            loaded(module.flag, false);
            loaded(module.mode, "B");
            loaded(module.group, Map.of("alpha", false, "beta", true));
            loaded(module.toggleBind().value(), "H");
            assertTrue(module.isShownInModuleList());

            ModulePersistence.loadStartupSettings(new Module[]{module});
            assertTrue(module.flag.get(), "good legacy key still applies");
            assertEquals("B", module.mode.get(), "rejected mode keeps the current value");
            assertFalse(module.group.get(LegacyGroupFlag.ALPHA), "rejected group keeps the current value");
            assertTrue(module.group.get(LegacyGroupFlag.BETA));
            assertEquals("H", module.toggleBind().serialized(), "rejected bind keeps the current value");
            assertFalse(module.isShownInModuleList(), "top-level alias is still applied");
            assertEquals(Boolean.TRUE, module.getConfigValue("enabled").get());
            ConfigSerializer.flushPending();
            assertArrayEquals(original, Files.readAllBytes(file),
                    "a rejected legacy value beside a good key must not rewrite the valid file with defaults");
            assertFalse(Files.exists(file.resolveSibling(file.getFileName() + ".bak")));
            assertFalse(module.isLifecycleEnabled());

            ModulePersistence.loadAndApply(module);
            assertTrue(module.flag.get(), "manual load reapplies the good legacy key");
            assertEquals("B", module.mode.get());
            assertFalse(module.group.get(LegacyGroupFlag.ALPHA));
            assertTrue(module.group.get(LegacyGroupFlag.BETA));
            assertEquals("H", module.toggleBind().serialized());
            assertFalse(module.isShownInModuleList());
            assertTrue(module.isEnabled());
            assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
            assertEquals(1, module.enableCount);
            ConfigSerializer.flushPending();
            assertArrayEquals(original, Files.readAllBytes(file));
            assertFalse(Files.exists(file.resolveSibling(file.getFileName() + ".bak")));

            assertTrue(module.flag.set(false).isApplied());
            ModulePersistence.loadAndApply(module);
            assertTrue(module.flag.get());
            assertEquals("B", module.mode.get());
            assertEquals("H", module.toggleBind().serialized());
            assertFalse(module.isShownInModuleList());
            assertTrue(module.isEnabled());
            assertEquals(1, module.enableCount, "re-reading an already active module must not call onEnable again");
            ConfigSerializer.flushPending();
            assertArrayEquals(original, Files.readAllBytes(file));
            assertFalse(Files.exists(file.resolveSibling(file.getFileName() + ".bak")));
        } finally {
            cleanup(module);
        }
    }

    private static Path moduleFile(Path root, String moduleId) {
        return root.resolve("modules").resolve("misc").resolve(moduleId + ".json");
    }

    private static void loaded(ConfigValue<?> value, Object json) {
        var status = value.fromJson(json).status();
        assertTrue(status == combatant.client.config.model.LoadResult.Status.APPLIED
                        || status == combatant.client.config.model.LoadResult.Status.UNCHANGED,
                status.name());
    }

    private static void cleanup(Module module) {
        if (module == null) return;
        try {
            if (module.isLifecycleEnabled()) module.setRuntimeEnabledTransient(false);
        } catch (RuntimeException ignored) {
        }
        try {
            module.toggleBind().detach();
        } catch (RuntimeException ignored) {
        }
        ErrorHandler.unregister(module);
    }
}
