/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigTestSupport;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ConfigServerBindingsAutoSavePollTest {
    private static final String ADDRESS = "example.org";
    private static final long T0 = 10_000_000_000L;
    private static final long QUIET_NANOS = 1_000_000_000L;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ConfigServerBindingsAutoSavePollTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ConfigServerBindingsAutoSavePollTest cleanup");
    }

    @ModuleInfo(id = "test_autosave_steady_probe", displayName = "AutoSave Steady Probe", category = ModuleCategory.MISC)
    private static final class SteadyProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    @ModuleInfo(id = "test_autosave_mutation_probe", displayName = "AutoSave Mutation Probe", category = ModuleCategory.MISC)
    private static final class MutationProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    @ModuleInfo(id = "test_autosave_registration_probe", displayName = "AutoSave Registration Probe", category = ModuleCategory.MISC)
    private static final class RegistrationProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    @ModuleInfo(id = "test_autosave_added_probe", displayName = "AutoSave Added Probe", category = ModuleCategory.MISC)
    private static final class AddedProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    @ModuleInfo(id = "test_autosave_reset_probe", displayName = "AutoSave Reset Probe", category = ModuleCategory.MISC)
    private static final class ResetProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    @ModuleInfo(id = "test_autosave_declaration_probe", displayName = "AutoSave Declaration Probe", category = ModuleCategory.MISC)
    private static final class DeclarationProbeModule extends Module {
        @SettingId("probe")
        private final CountingStringValue probe = new CountingStringValue("autosave_probe_value", "a");
    }

    /** Counts profile serializations without altering the StringValue model. */
    private static final class CountingStringValue extends StringValue {
        private final AtomicInteger serializations = new AtomicInteger();

        private CountingStringValue(String name, String def) {
            super(name, def);
        }

        @Override
        public Object toJson() {
            serializations.incrementAndGet();
            return super.toJson();
        }

        int serializations() {
            return serializations.get();
        }

        void resetSerializations() {
            serializations.set(0);
        }
    }

    @Test
    void unchangedModuleProfileSkipsCollectionOnPeriodicPolls() throws Exception {
        Path root = directory.resolve("combatant-steady");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(root)) {
            SteadyProbeModule module = new SteadyProbeModule();
            ModuleManager.register(module);
            CountingStringValue probe = probe(module);
            ConfigServerBindings bindings = activate(root, module, "autosave-steady");

            bindings.pollActiveProfiles(ADDRESS, T0);
            assertEquals(1, probe.serializations(), "first poll after apply refreshes tracking");
            probe.resetSerializations();

            bindings.pollActiveProfiles(ADDRESS, T0 + QUIET_NANOS);
            bindings.pollActiveProfiles(ADDRESS, T0 + 2 * QUIET_NANOS);
            bindings.pollActiveProfiles(ADDRESS, T0 + 3 * QUIET_NANOS);
            assertEquals(0, probe.serializations(), "unchanged polls must not rescan module profile values");
        }
    }

    @Test
    void configValueMutationTriggersPollAndPersistedSave() throws Exception {
        Path root = directory.resolve("combatant-mutation");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(root)) {
            MutationProbeModule module = new MutationProbeModule();
            ModuleManager.register(module);
            CountingStringValue probe = probe(module);
            ConfigServerBindings bindings = activate(root, module, "autosave-mutation");

            bindings.pollActiveProfiles(ADDRESS, T0);
            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady poll must skip before mutation");

            long revisionBefore = ConfigValue.globalRevision();
            assertTrue(probe.set("b").isApplied());
            assertNotEquals(revisionBefore, ConfigValue.globalRevision(), "mutation must advance the global revision");

            bindings.pollActiveProfiles(ADDRESS, T0 + 2 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "config revision change must trigger collection");
            assertEquals("a", storedValue("autosave-mutation", module, "autosave_probe_value"),
                    "quiet window must defer persistence");

            bindings.pollActiveProfiles(ADDRESS, T0 + 3 * QUIET_NANOS);
            assertEquals("b", storedValue("autosave-mutation", module, "autosave_probe_value"),
                    "pending mutation must persist once the quiet window elapses");

            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + 4 * QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady state after save must skip again");
        }
    }

    @Test
    void moduleEnablementAndRegistrationRevisionTriggerPolls() throws Exception {
        Path root = directory.resolve("combatant-registration");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(root)) {
            RegistrationProbeModule module = new RegistrationProbeModule();
            ModuleManager.register(module);
            CountingStringValue probe = probe(module);
            ConfigServerBindings bindings = activate(root, module, "autosave-registration");

            bindings.pollActiveProfiles(ADDRESS, T0);
            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady poll must skip before enablement");

            @SuppressWarnings("unchecked")
            ConfigValue<Boolean> enabled = (ConfigValue<Boolean>) module.getConfigValue("enabled");
            assertNotNull(enabled);
            long revisionBefore = ConfigValue.globalRevision();
            assertTrue(enabled.set(true).isApplied());
            assertNotEquals(revisionBefore, ConfigValue.globalRevision(), "enablement must advance the global revision");

            bindings.pollActiveProfiles(ADDRESS, T0 + 2 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "module enablement must trigger a poll");

            probe.resetSerializations();
            AddedProbeModule added = new AddedProbeModule();
            CountingStringValue addedProbe = probe(added);
            addedProbe.resetSerializations();
            long registrationBefore = ModuleManager.registrationRevision();
            ModuleManager.register(added);
            assertNotEquals(registrationBefore, ModuleManager.registrationRevision(),
                    "module registration must advance registrationRevision");

            bindings.pollActiveProfiles(ADDRESS, T0 + 3 * QUIET_NANOS);
            assertTrue(addedProbe.serializations() > 0, "registration revision change must trigger collection");
            assertTrue(probe.serializations() > 0, "pending dirty poll must still collect");

            bindings.pollActiveProfiles(ADDRESS, T0 + 4 * QUIET_NANOS);
            ConfigProfileEntry storedModule = storedEntry("autosave-registration", "module:" + module.name());
            ConfigProfileEntry storedAdded = storedEntry("autosave-registration", "module:" + added.name());
            assertNotNull(storedModule);
            assertNotNull(storedAdded);
            assertEquals(Boolean.TRUE, storedModule.values().get("enabled"), "enablement must persist");
            assertEquals("a", storedAdded.values().get("autosave_probe_value"), "registered module must persist");

            addedProbe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + 5 * QUIET_NANOS);
            assertEquals(0, addedProbe.serializations(), "steady state after save must skip again");
        }
    }

    @Test
    void profileApplySaveAndBindingChangesResetRevisionTracking() throws Exception {
        Path root = directory.resolve("combatant-reset");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(root)) {
            ResetProbeModule module = new ResetProbeModule();
            ModuleManager.register(module);
            CountingStringValue probe = probe(module);
            ConfigServerBindings bindings = activate(root, module, "autosave-reset");

            bindings.pollActiveProfiles(ADDRESS, T0);
            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady poll must skip before reset");

            List<ConfigProfileEntry> current = new ConfigProfileCollector().collectEntries(ConfigProfileType.MODULES);
            probe.resetSerializations();
            bindings.saved(ConfigProfileType.MODULES, "autosave-reset", current);
            bindings.pollActiveProfiles(ADDRESS, T0 + 2 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "manual saved() refresh must force a fresh poll");

            ConfigProfileSnapshot reapplied = snapshot("autosave-reset", current);
            bindings.appliedAt(ConfigProfileType.MODULES, reapplied, ADDRESS);
            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + 3 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "applied profile must force a fresh poll");

            probe.resetSerializations();
            bindings.unbind(ConfigProfileType.MODULES, ADDRESS);
            bindings.set(ConfigProfileType.MODULES, "autosave-reset", ADDRESS);
            bindings.pollActiveProfiles(ADDRESS, T0 + 4 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "binding change must force a fresh poll");

            probe.resetSerializations();
            bindings.reload();
            bindings.pollActiveProfiles(ADDRESS, T0 + 5 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "binding reload must force a fresh poll");
        }
    }

    @Test
    void moduleDeclarationChangeTriggersPollAndPersistedSave() throws Exception {
        Path root = directory.resolve("combatant-declaration");
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(root)) {
            DeclarationProbeModule module = new DeclarationProbeModule();
            ModuleManager.register(module);
            CountingStringValue probe = probe(module);
            ConfigServerBindings bindings = activate(root, module, "autosave-declaration");

            bindings.pollActiveProfiles(ADDRESS, T0);
            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady poll must skip before declaration change");

            StringValue extensionValue = new StringValue("autosave_extension_value", "x");
            long revisionBefore = ConfigValue.globalRevision();
            assertTrue(module.addExtensionSetting(new Object(), SettingDef.infer("extension", extensionValue)));
            assertEquals(revisionBefore, ConfigValue.globalRevision(), "declaration must not require a value mutation");

            bindings.pollActiveProfiles(ADDRESS, T0 + 2 * QUIET_NANOS);
            assertTrue(probe.serializations() > 0, "module declaration change must trigger collection");

            bindings.pollActiveProfiles(ADDRESS, T0 + 3 * QUIET_NANOS);
            assertEquals("x", storedValue("autosave-declaration", module, "autosave_extension_value"),
                    "new extension declaration must persist after the quiet window");

            probe.resetSerializations();
            bindings.pollActiveProfiles(ADDRESS, T0 + 4 * QUIET_NANOS);
            assertEquals(0, probe.serializations(), "steady state after declaration save must skip again");
        }
    }

    private ConfigServerBindings activate(Path root, Module module, String profileId) throws Exception {
        CountingStringValue probe = probe(module);
        probe.bindOwnerThread(Thread.currentThread());
        ConfigServerBindings bindings = new ConfigServerBindings(
                root.resolve("profiles").resolve("server-bindings.properties"));
        bindings.set(ConfigProfileType.MODULES, profileId, ADDRESS);
        List<ConfigProfileEntry> entries = new ConfigProfileCollector().collectEntries(ConfigProfileType.MODULES);
        ConfigProfileSnapshot snapshot = snapshot(profileId, entries);
        ConfigProfileService.INSTANCE.storage().save(snapshot);
        bindings.appliedAt(ConfigProfileType.MODULES, snapshot, ADDRESS);
        probe.resetSerializations();
        return bindings;
    }

    private static CountingStringValue probe(Module module) {
        ConfigValue<?> value = module.getConfigValue("autosave_probe_value");
        assertNotNull(value, "probe setting must be declared");
        return (CountingStringValue) value;
    }

    private static ConfigProfileSnapshot snapshot(String profileId, List<ConfigProfileEntry> entries) {
        return new ConfigProfileSnapshot(
                new ConfigProfileMeta(profileId, "AutoSave Probe", ConfigProfileType.MODULES, "tester",
                        1L, 2L, ConfigProfileBinaryCodec.VERSION),
                entries);
    }

    private static ConfigProfileEntry storedEntry(String profileId, String ownerId) throws Exception {
        ConfigProfileSnapshot stored = ConfigProfileService.INSTANCE.read(ConfigProfileType.MODULES, profileId);
        for (ConfigProfileEntry entry : stored.entries()) {
            if (entry.ownerId().equals(ownerId)) return entry;
        }
        return null;
    }

    private static Object storedValue(String profileId, Module module, String key) throws Exception {
        ConfigProfileEntry entry = storedEntry(profileId, "module:" + module.name());
        assertNotNull(entry, "stored module entry must exist");
        return entry.values().get(key);
    }
}
