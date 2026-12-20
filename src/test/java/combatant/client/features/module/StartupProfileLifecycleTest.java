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
import combatant.client.config.SettingId;
import combatant.client.config.model.Reason;
import combatant.client.config.profile.ConfigProfileApplier;
import combatant.client.config.profile.ConfigProfileBinaryCodec;
import combatant.client.config.profile.ConfigProfileEntry;
import combatant.client.config.profile.ConfigProfileMeta;
import combatant.client.config.profile.ConfigProfileService;
import combatant.client.config.profile.ConfigProfileSnapshot;
import combatant.client.config.profile.ConfigProfileType;
import combatant.client.config.profile.ConfigServerBindings;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.StringValue;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.client.Minecraft;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sun.misc.Unsafe;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

final class StartupProfileLifecycleTest {
    private static final String ENABLED_ID = "test_startup_profile_enabled";
    private static final String DISABLED_ID = "test_startup_profile_disabled";
    private static final String FAILING_ID = "test_startup_profile_failing";
    private static final String UNAVAILABLE_ID = "test_startup_profile_unavailable";
    private static final String PROFILE_ID = "bound_profile";
    private static final String BOUND_ADDRESS = "bound.example";

    @TempDir
    Path temporary;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("StartupProfileLifecycleTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("StartupProfileLifecycleTest cleanup");
    }

    @ModuleInfo(id = ENABLED_ID, displayName = "Startup Profile Enabled", category = ModuleCategory.MISC)
    private static final class EnabledProbeModule extends Module {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_startup_profile_flag", false);
        @SettingId("text") private final StringValue text = new StringValue("test_startup_profile_text", "default");

        int enableCount;
        int disableCount;
        ModuleActivationSource sourceInEnable = ModuleActivationSource.NONE;

        @Override
        public void onEnable() {
            enableCount++;
            sourceInEnable = getActivationSource();
        }

        @Override
        public void onDisable() {
            disableCount++;
        }
    }

    @ModuleInfo(id = DISABLED_ID, displayName = "Startup Profile Disabled", category = ModuleCategory.MISC)
    private static final class DisabledProbeModule extends Module {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_startup_profile_flag", false);
        @SettingId("text") private final StringValue text = new StringValue("test_startup_profile_text", "default");

        int enableCount;
        int disableCount;
        ModuleActivationSource sourceInEnable = ModuleActivationSource.NONE;

        @Override
        public void onEnable() {
            enableCount++;
            sourceInEnable = getActivationSource();
        }

        @Override
        public void onDisable() {
            disableCount++;
        }
    }

    @ModuleInfo(id = FAILING_ID, displayName = "Startup Profile Failing", category = ModuleCategory.MISC)
    private static final class FailingProbeModule extends Module {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_startup_profile_flag", false);
        @SettingId("text") private final StringValue text = new StringValue("test_startup_profile_text", "default");

        int enableAttempts;

        @Override
        public void onEnable() {
            enableAttempts++;
            throw new IllegalStateException("startup enable failure");
        }
    }

    @ModuleInfo(id = UNAVAILABLE_ID, displayName = "Startup Profile Unavailable", category = ModuleCategory.MISC)
    private static final class UnavailableProbeModule extends Module {
        @SettingId("flag") private final BooleanValue flag = new BooleanValue("test_startup_profile_flag", false);
        @SettingId("text") private final StringValue text = new StringValue("test_startup_profile_text", "default");

        int enableCount;
        Reason unavailable = Reason.of("test.startup.unavailable");

        @Override
        protected Reason getUnavailabilityReason() {
            return unavailable;
        }

        @Override
        public void onEnable() {
            enableCount++;
        }
    }

    @Test
    void startupBoundProfileLogoutReloginAndRelaunchKeepConfigAndActivateOnce() throws Exception {
        Path root = temporary.resolve("combatant");
        Path alphaFile = writeModule(root, ENABLED_ID, """
                {
                  "enabled": true,
                  "activation_source": "manual",
                  "show_in_module_list": true,
                  "bind": "R",
                  "test_startup_profile_flag": true,
                  "test_startup_profile_text": "disk-alpha"
                }
                """);
        Path betaFile = writeModule(root, DISABLED_ID, """
                {
                  "enabled": false,
                  "activation_source": "none",
                  "show_in_module_list": true,
                  "bind": "H",
                  "test_startup_profile_flag": false,
                  "test_startup_profile_text": "disk-beta"
                }
                """);
        byte[] alphaDisk = Files.readAllBytes(alphaFile);
        byte[] betaDisk = Files.readAllBytes(betaFile);

        EnabledProbeModule alpha = null;
        DisabledProbeModule beta = null;
        EnabledProbeModule freshAlpha = null;
        DisabledProbeModule freshBeta = null;
        Thread initializerThread = new Thread("fabric-initializer-before-game-thread");
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root);
             MinecraftHarness minecraft = MinecraftHarness.install(initializerThread)) {
            try {
                alpha = new EnabledProbeModule();
                beta = new DisabledProbeModule();
                ModuleManager.register(alpha);
                ModuleManager.register(beta);

                saveProfile();
                ConfigServerBindings.INSTANCE.set(ConfigProfileType.MODULES, PROFILE_ID, BOUND_ADDRESS);
                assertEquals(PROFILE_ID, ConfigServerBindings.INSTANCE.boundProfile(ConfigProfileType.MODULES, BOUND_ADDRESS));
                assertTrue(ConfigServerBindings.INSTANCE.isBound(ConfigProfileType.MODULES, PROFILE_ID, BOUND_ADDRESS));
                assertBindingFile(root);

                ModulePersistence.loadStartupSettings(new Module[]{alpha, beta});
                assertConfigValues(alpha, true, ModuleActivationSource.MANUAL, "R", true, "disk-alpha");
                assertConfigValues(beta, false, ModuleActivationSource.NONE, "H", false, "disk-beta");
                assertFalse(alpha.isLifecycleEnabled());
                assertFalse(beta.isLifecycleEnabled());
                assertEquals(ModuleActivationSource.NONE, alpha.getActivationSource());
                assertEquals(0, alpha.enableCount);
                assertEquals(0, beta.enableCount);
                assertFilesUnchanged(alphaFile, alphaDisk, betaFile, betaDisk);

                minecraft.bindCurrentThread();
                ModulePersistence.activateStartupModules(new Module[]{alpha, beta});
                assertTrue(alpha.isEnabled());
                assertEquals(ModuleActivationSource.MANUAL, alpha.getActivationSource());
                assertEquals(ModuleActivationSource.MANUAL, alpha.sourceInEnable);
                assertEquals(1, alpha.enableCount);
                assertFalse(beta.isEnabled());
                assertEquals(ModuleActivationSource.NONE, beta.getActivationSource());
                assertEquals(0, beta.enableCount);
                assertFilesUnchanged(alphaFile, alphaDisk, betaFile, betaDisk);

                String bound = ConfigServerBindings.INSTANCE.boundProfile(ConfigProfileType.MODULES, BOUND_ADDRESS);
                assertEquals(PROFILE_ID, bound);
                ConfigProfileApplier.ApplyResult applied =
                        ConfigProfileService.INSTANCE.apply(ConfigProfileType.MODULES, bound);
                assertEquals(2, applied.appliedOwners());
                assertEquals(0, applied.missingOwners());
                assertEquals(0, applied.missingValues());
                assertEquals(0, applied.rejectedValues());
                assertEquals(0, applied.preservedIntentValues());
                assertEquals(PROFILE_ID, ConfigServerBindings.INSTANCE.activeProfile(ConfigProfileType.MODULES));
                assertConfigValues(alpha, true, ModuleActivationSource.CONFIG, "G", true, "profile-alpha");
                assertEquals(ModuleActivationSource.CONFIG, alpha.getActivationSource());
                assertEquals(ModuleActivationSource.MANUAL, alpha.sourceInEnable);
                assertEquals(1, alpha.enableCount);
                assertFalse(alpha.isShownInModuleList());
                assertConfigValues(beta, false, ModuleActivationSource.NONE, "B", true, "profile-beta");
                assertEquals(ModuleActivationSource.NONE, beta.getActivationSource());
                assertEquals(0, beta.enableCount);

                assertTrue(alpha.text.set("edited-session").isApplied());
                ConfigServerBindings.INSTANCE.onWorldChange(
                        new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
                assertNull(ConfigServerBindings.INSTANCE.activeProfile(ConfigProfileType.MODULES));
                assertTrue(ConfigServerBindings.INSTANCE.isBound(ConfigProfileType.MODULES, PROFILE_ID, BOUND_ADDRESS));
                assertBindingFile(root);
                assertEquals("edited-session", storedValue(PROFILE_ID, "module:" + alpha.name(),
                        "test_startup_profile_text"));
                assertEquals("profile-beta", storedValue(PROFILE_ID, "module:" + beta.name(),
                        "test_startup_profile_text"));

                ConfigSerializer.flushPending();
                assertPersistedModule(alphaFile, true, "config", "G", true, "edited-session");
                assertPersistedModule(betaFile, false, "none", "B", true, "profile-beta");

                String rebound = ConfigServerBindings.INSTANCE.boundProfile(ConfigProfileType.MODULES, BOUND_ADDRESS);
                assertEquals(PROFILE_ID, rebound);
                ConfigProfileService.INSTANCE.apply(ConfigProfileType.MODULES, rebound);
                assertEquals(PROFILE_ID, ConfigServerBindings.INSTANCE.activeProfile(ConfigProfileType.MODULES));
                assertEquals(1, alpha.enableCount);
                assertConfigValues(alpha, true, ModuleActivationSource.CONFIG, "G", true, "edited-session");
                assertConfigValues(beta, false, ModuleActivationSource.NONE, "B", true, "profile-beta");
                ConfigSerializer.flushPending();
                ConfigServerBindings.INSTANCE.onWorldChange(
                        new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
                assertNull(ConfigServerBindings.INSTANCE.activeProfile(ConfigProfileType.MODULES));
                assertTrue(ConfigServerBindings.INSTANCE.isBound(ConfigProfileType.MODULES, PROFILE_ID, BOUND_ADDRESS));
                byte[] alphaPersisted = Files.readAllBytes(alphaFile);
                byte[] betaPersisted = Files.readAllBytes(betaFile);
                // A relaunch observes the current primary files; any save during load/activation rotates a .bak.
                Files.deleteIfExists(alphaFile.resolveSibling(alphaFile.getFileName() + ".bak"));
                Files.deleteIfExists(betaFile.resolveSibling(betaFile.getFileName() + ".bak"));

                freshAlpha = new EnabledProbeModule();
                freshBeta = new DisabledProbeModule();
                minecraft.setGameThread(new Thread("fabric-initializer-relaunch"));
                ModulePersistence.loadStartupSettings(new Module[]{freshAlpha, freshBeta});
                assertConfigValues(freshAlpha, true, ModuleActivationSource.CONFIG, "G", true, "edited-session");
                assertConfigValues(freshBeta, false, ModuleActivationSource.NONE, "B", true, "profile-beta");
                assertFalse(freshAlpha.isLifecycleEnabled());
                assertEquals(0, freshAlpha.enableCount);
                assertFilesUnchanged(alphaFile, alphaPersisted, betaFile, betaPersisted);

                minecraft.bindCurrentThread();
                ModulePersistence.activateStartupModules(new Module[]{freshAlpha, freshBeta});
                assertTrue(freshAlpha.isEnabled());
                assertEquals(ModuleActivationSource.CONFIG, freshAlpha.getActivationSource());
                assertEquals(ModuleActivationSource.CONFIG, freshAlpha.sourceInEnable);
                assertEquals(1, freshAlpha.enableCount);
                assertFalse(freshBeta.isEnabled());
                assertEquals(ModuleActivationSource.NONE, freshBeta.getActivationSource());
                assertEquals(0, freshBeta.enableCount);
                assertFilesUnchanged(alphaFile, alphaPersisted, betaFile, betaPersisted);
            } finally {
                minecraft.bindCurrentThread();
                ConfigSerializer.flushPending();
                cleanupFresh(freshAlpha, freshBeta);
                cleanupProbe(alpha, beta);
            }
        }
    }

    @Test
    void startupActivationRefusesForeignThreadAndActivatesAfterClientThreadIsBound() throws Exception {
        Path root = temporary.resolve("combatant");
        Path file = writeModule(root, ENABLED_ID, """
                {
                  "enabled": true,
                  "activation_source": "manual",
                  "show_in_module_list": true,
                  "bind": "R",
                  "test_startup_profile_flag": true,
                  "test_startup_profile_text": "foreign-thread"
                }
                """);
        byte[] before = Files.readAllBytes(file);
        EnabledProbeModule module = null;
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root);
             MinecraftHarness minecraft = MinecraftHarness.install(new Thread("fabric-initializer"))) {
            try {
                module = new EnabledProbeModule();
                ModulePersistence.loadStartupSettings(new Module[]{module});
                assertFalse(module.isLifecycleEnabled());
                assertEquals(0, module.enableCount);

                ModulePersistence.activateStartupModules(new Module[]{module});
                assertFalse(module.isEnabled());
                assertFalse(module.isLifecycleEnabled());
                assertEquals(ModuleActivationSource.NONE, module.getActivationSource());
                assertEquals(0, module.enableCount);
                assertConfigValues(module, true, ModuleActivationSource.MANUAL, "R", true, "foreign-thread");
                assertTrue(ErrorHandler.canRun(module));
                assertArrayEquals(before, Files.readAllBytes(file));
                assertFalse(Files.exists(file.resolveSibling(file.getFileName() + ".bak")));

                minecraft.bindCurrentThread();
                ModulePersistence.activateStartupModules(new Module[]{module});
                assertTrue(module.isEnabled());
                assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
                assertEquals(ModuleActivationSource.MANUAL, module.sourceInEnable);
                assertEquals(1, module.enableCount);
                assertArrayEquals(before, Files.readAllBytes(file));
            } finally {
                minecraft.bindCurrentThread();
                ConfigSerializer.flushPending();
                cleanupProbe(module);
            }
        }
    }

    @Test
    void startupActivationFailurePreservesConfiguredSettingsAndDoesNotRewriteFile() throws Exception {
        Path root = temporary.resolve("combatant");
        Path file = writeModule(root, FAILING_ID, """
                {
                  "enabled": true,
                  "activation_source": "manual",
                  "show_in_module_list": true,
                  "bind": "R",
                  "test_startup_profile_flag": true,
                  "test_startup_profile_text": "keep-on-failure"
                }
                """);
        byte[] before = Files.readAllBytes(file);
        FileTime modified = Files.getLastModifiedTime(file);
        FailingProbeModule module = null;
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root);
             MinecraftHarness minecraft = MinecraftHarness.install(new Thread("fabric-initializer"))) {
            try {
                module = new FailingProbeModule();
                ModulePersistence.loadStartupSettings(new Module[]{module});
                minecraft.bindCurrentThread();
                ModulePersistence.activateStartupModules(new Module[]{module});

                assertEquals(1, module.enableAttempts);
                assertFalse(module.isEnabled());
                assertFalse(module.isLifecycleEnabled());
                assertEquals(ModuleActivationSource.NONE, module.getActivationSource());
                assertEquals(Boolean.TRUE, module.flag.get());
                assertEquals("keep-on-failure", module.text.get());
                assertEquals("R", module.toggleBind().serialized());
                assertEquals(Boolean.TRUE, module.getConfigValue("enabled").get());
                assertEquals("manual", module.getConfigValue("activation_source").get().toString().toLowerCase());
                ConfigSerializer.flushPending();
                assertArrayEquals(before, Files.readAllBytes(file));
                assertEquals(modified, Files.getLastModifiedTime(file));
                assertFalse(Files.exists(file.resolveSibling(file.getFileName() + ".bak")));
            } finally {
                minecraft.bindCurrentThread();
                ConfigSerializer.flushPending();
                cleanupProbe(module);
            }
        }
    }

    @Test
    void startupActivationHonorsAvailabilityWithoutLosingConfiguredState() throws Exception {
        Path root = temporary.resolve("combatant");
        Path file = writeModule(root, UNAVAILABLE_ID, """
                {
                  "enabled": true,
                  "activation_source": "manual",
                  "show_in_module_list": true,
                  "bind": "R",
                  "test_startup_profile_flag": true,
                  "test_startup_profile_text": "unavailable-later"
                }
                """);
        byte[] before = Files.readAllBytes(file);
        UnavailableProbeModule module = null;
        try (ConfigTestSupport ignoredRoot = ConfigTestSupport.useRoot(root);
             MinecraftHarness minecraft = MinecraftHarness.install(new Thread("fabric-initializer"))) {
            try {
                module = new UnavailableProbeModule();
                ModulePersistence.loadStartupSettings(new Module[]{module});
                minecraft.bindCurrentThread();
                ModulePersistence.activateStartupModules(new Module[]{module});
                assertFalse(module.isEnabled());
                assertFalse(module.isLifecycleEnabled());
                assertEquals(ModuleActivationSource.NONE, module.getActivationSource());
                assertEquals(0, module.enableCount);
                assertEquals(Boolean.TRUE, module.flag.get());
                assertEquals("unavailable-later", module.text.get());
                assertEquals("R", module.toggleBind().serialized());
                assertEquals(Boolean.TRUE, module.getConfigValue("enabled").get());
                assertEquals("manual", module.getConfigValue("activation_source").get().toString().toLowerCase());
                assertTrue(ErrorHandler.canRun(module));
                assertArrayEquals(before, Files.readAllBytes(file));

                module.unavailable = null;
                ModulePersistence.activateStartupModules(new Module[]{module});
                assertTrue(module.isEnabled());
                assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
                assertEquals(1, module.enableCount);
                assertArrayEquals(before, Files.readAllBytes(file));
            } finally {
                minecraft.bindCurrentThread();
                ConfigSerializer.flushPending();
                cleanupProbe(module);
            }
        }
    }

    private static Path writeModule(Path root, String id, String json) throws Exception {
        Path path = root.resolve("modules").resolve("misc").resolve(id + ".json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, json);
        return path;
    }

    private static void saveProfile() throws Exception {
        Map<String, Object> alpha = new LinkedHashMap<>();
        alpha.put("enabled", true);
        alpha.put("activation_source", "config");
        alpha.put("show_in_module_list", false);
        alpha.put("bind", "G");
        alpha.put("test_startup_profile_flag", true);
        alpha.put("test_startup_profile_text", "profile-alpha");
        Map<String, Object> beta = new LinkedHashMap<>();
        beta.put("enabled", false);
        beta.put("activation_source", "none");
        beta.put("show_in_module_list", true);
        beta.put("bind", "B");
        beta.put("test_startup_profile_flag", true);
        beta.put("test_startup_profile_text", "profile-beta");
        ConfigProfileSnapshot snapshot = new ConfigProfileSnapshot(
                new ConfigProfileMeta(PROFILE_ID, "Bound Profile", ConfigProfileType.MODULES, "tester",
                        1L, 2L, ConfigProfileBinaryCodec.VERSION),
                List.of(new ConfigProfileEntry("module:" + ENABLED_ID, "Enabled", alpha),
                        new ConfigProfileEntry("module:" + DISABLED_ID, "Disabled", beta)));
        ConfigProfileService.INSTANCE.storage().save(snapshot);
    }

    private static String storedValue(String profileId, String ownerId, String key) throws Exception {
        ConfigProfileSnapshot stored = ConfigProfileService.INSTANCE.read(ConfigProfileType.MODULES, profileId);
        return stored.entries().stream()
                .filter(entry -> entry.ownerId().equals(ownerId))
                .findFirst()
                .map(entry -> String.valueOf(entry.values().get(key)))
                .orElseThrow();
    }

    private static void assertBindingFile(Path root) throws Exception {
        Path file = root.resolve("profiles").resolve("server-bindings.properties");
        assertTrue(Files.isRegularFile(file));
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        }
        assertEquals(PROFILE_ID, properties.getProperty("modules|" + BOUND_ADDRESS));
    }

    private static void assertConfigValues(Module module, boolean enabled, ModuleActivationSource source,
                                           String bind, boolean flag, String text) {
        assertEquals(enabled, module.getConfigValue("enabled").get());
        assertEquals(source, module.getConfigValue("activation_source").get());
        assertEquals(bind, module.toggleBind().serialized());
        assertEquals(flag, module.getConfigValue("test_startup_profile_flag").get());
        assertEquals(text, module.getConfigValue("test_startup_profile_text").get());
    }

    private static void assertPersistedModule(Path file, boolean enabled, String source, String bind,
                                              boolean flag, String text) throws Exception {
        JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        assertEquals(enabled, root.get("enabled").getAsBoolean());
        assertEquals(source, root.get("activation_source").getAsString());
        assertEquals(bind, root.get("bind").getAsString());
        assertEquals(flag, root.get("test_startup_profile_flag").getAsBoolean());
        assertEquals(text, root.get("test_startup_profile_text").getAsString());
        assertFalse(root.has("settings"));
    }

    private static void assertFilesUnchanged(Path first, byte[] firstBytes, Path second, byte[] secondBytes)
            throws Exception {
        assertArrayEquals(firstBytes, Files.readAllBytes(first));
        assertArrayEquals(secondBytes, Files.readAllBytes(second));
        assertFalse(Files.exists(first.resolveSibling(first.getFileName() + ".bak")));
        assertFalse(Files.exists(second.resolveSibling(second.getFileName() + ".bak")));
        try (var files = Files.list(first.getParent())) {
            Set<String> names = files.map(path -> path.getFileName().toString()).collect(Collectors.toSet());
            assertEquals(Set.of(first.getFileName().toString(), second.getFileName().toString()), names);
        }
    }

    private static void cleanupProbe(Module... modules) {
        for (Module module : modules) {
            if (module == null) continue;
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

    private static void cleanupFresh(Module... modules) {
        cleanupProbe(modules);
    }

    private static final class MinecraftHarness implements AutoCloseable {
        private static final Unsafe UNSAFE;
        private static final Field INSTANCE;
        private static final Field GAME_THREAD;

        static {
            try {
                Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
                unsafeField.setAccessible(true);
                UNSAFE = (Unsafe) unsafeField.get(null);
                INSTANCE = Minecraft.class.getDeclaredField("instance");
                INSTANCE.setAccessible(true);
                GAME_THREAD = Minecraft.class.getDeclaredField("gameThread");
                GAME_THREAD.setAccessible(true);
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }

        private final Minecraft previous;
        private final Minecraft fake;

        private MinecraftHarness(Thread initialThread) throws Exception {
            previous = (Minecraft) INSTANCE.get(null);
            fake = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
            GAME_THREAD.set(fake, initialThread);
            INSTANCE.set(null, fake);
        }

        static MinecraftHarness install(Thread initialThread) throws Exception {
            return new MinecraftHarness(initialThread);
        }

        void setGameThread(Thread thread) throws Exception {
            GAME_THREAD.set(fake, thread);
        }

        void bindCurrentThread() throws Exception {
            setGameThread(Thread.currentThread());
        }

        @Override
        public void close() throws Exception {
            INSTANCE.set(null, previous);
        }
    }
}
