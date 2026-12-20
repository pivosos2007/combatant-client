/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import combatant.client.api.v0.module.CombatantModuleExtension;
import combatant.client.api.v0.module.ModuleExtensionContext;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AddonLifecycleTest {
    private static final String ADDON_ID = "test_addon_lifecycle";

    @ModuleInfo(id = "test_addon_extension_target", displayName = "Test Extension Target", category = ModuleCategory.MISC)
    private static final class ExtensionTargetModule extends Module {
    }

    @ModuleInfo(id = "test_addon_owned_module", displayName = "Test Owned Module", category = ModuleCategory.MISC)
    private static final class OwnedModule extends Module {
    }

    @ModuleInfo(id = "test_addon_transactional_target", displayName = "Test Transactional Extension",
            category = ModuleCategory.MISC)
    private static final class TransactionalTargetModule extends Module {
        @SettingId("test_addon_mode") private final ModeValue mode = new ModeValue("test_addon_mode", "A", "A");
    }

    @ModuleInfo(id = "test_addon_registered_target", displayName = "Test Registered Extension",
            category = ModuleCategory.MISC)
    private static final class RegisteredTargetModule extends Module {
        @SettingId("test_addon_registered_mode") private final ModeValue mode = new ModeValue("test_addon_registered_mode", "A", "A");
    }

    @ModuleInfo(id = "test_addon_removal_target", displayName = "Test Extension Removal",
            category = ModuleCategory.MISC)
    private static final class RemovalTargetModule extends Module {
        @SettingId("test_addon_removal_mode") private final ModeValue mode = new ModeValue("test_addon_removal_mode", "A", "A");
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("AddonLifecycleTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("AddonLifecycleTest cleanup");
    }

    @Test
    void failedModuleExtensionRegistrationIsNotRetained() throws Exception {
        ExtensionTargetModule module = new ExtensionTargetModule();
        ModuleManager.register(module);
        AtomicBoolean unregisterCalled = new AtomicBoolean();
        CombatantModuleExtension failing = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext context) {
                throw new IllegalStateException("registration failed");
            }

            @Override
            public void onUnregister(ModuleExtensionContext context) {
                unregisterCalled.set(true);
            }
        };

        assertFalse(ModuleExtensionManager.register(ADDON_ID, module.name(), failing));
        assertFalse(unregisterCalled.get());

        Field extensionsField = ModuleExtensionManager.class.getDeclaredField("EXTENSIONS");
        extensionsField.setAccessible(true);
        Map<?, ?> extensions = (Map<?, ?>) extensionsField.get(null);
        assertFalse(extensions.containsKey(module.name()));
    }

    @Test
    void failedExtensionRegistrationRollsBackSettingsAndModeOptions() {
        TransactionalTargetModule module = new TransactionalTargetModule();
        ModuleManager.register(module);
        AtomicReference<BooleanValue> added = new AtomicReference<>();
        CombatantModuleExtension failing = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext context) {
                BooleanValue value = new BooleanValue("test_addon_failed_flag", false);
                added.set(value);
                context.addSetting(SettingDef.bool("failed_flag", value));
                assertTrue(context.addModeOption("test_addon_mode", "B"));
                throw new IllegalStateException("registration failed after mutation");
            }
        };

        assertFalse(ModuleExtensionManager.register("test_addon_rollback", module.name(), failing));
        assertNull(module.getConfigValue("test_addon_failed_flag"));
        assertFalse(module.getSettingDefs().stream().anyMatch(def -> def.id().equals("failed_flag")));
        ModeValue mode = (ModeValue) module.getConfigValue("test_addon_mode");
        assertFalse(mode.getOptions().contains("B"));
        assertTrue(added.get().disposed());
    }

    @Test
    void unregisteringAddonAndModuleReleasesExtensionSettingsAndOptions() {
        RegisteredTargetModule registeredModule = new RegisteredTargetModule();
        ModuleManager.register(registeredModule);
        CombatantModuleExtension extension = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext context) {
                context.addSetting(SettingDef.bool("registered_flag", new BooleanValue("test_addon_flag", false)));
                assertTrue(context.addModeOption("test_addon_registered_mode", "B"));
            }
        };
        assertTrue(ModuleExtensionManager.register("test_addon_unregister", registeredModule.name(), extension));
        assertEquals("B", ((ModeValue) registeredModule.getConfigValue("test_addon_registered_mode")).getOptions().get(1));
        assertEquals(1, ModuleExtensionManager.unregisterAddon("test_addon_unregister"));
        assertNull(registeredModule.getConfigValue("test_addon_flag"));
        assertFalse(registeredModule.getSettingDefs().stream().anyMatch(def -> def.id().equals("registered_flag")));
        assertFalse(((ModeValue) registeredModule.getConfigValue("test_addon_registered_mode")).getOptions().contains("B"));

        RemovalTargetModule removalModule = new RemovalTargetModule();
        ModuleManager.register(removalModule);
        AtomicInteger moduleUnregisterCalls = new AtomicInteger();
        AtomicBoolean settingPresentDuringUnregister = new AtomicBoolean();
        CombatantModuleExtension moduleExtension = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext context) {
                context.addSetting(SettingDef.bool("module_flag", new BooleanValue("test_addon_module_flag", false)));
            }

            @Override
            public void onUnregister(ModuleExtensionContext context) {
                moduleUnregisterCalls.incrementAndGet();
                settingPresentDuringUnregister.set(context.module().getConfigValue("test_addon_module_flag") != null);
                throw new IllegalStateException("extension cleanup hook failed");
            }
        };
        assertTrue(ModuleExtensionManager.register("test_addon_module_removal", removalModule.name(), moduleExtension));
        assertEquals(1, ModuleExtensionManager.unregisterModule(removalModule));
        assertEquals(1, moduleUnregisterCalls.get());
        assertTrue(settingPresentDuringUnregister.get());
        assertNull(removalModule.getConfigValue("test_addon_module_flag"));
    }

    @Test
    void contextDoesNotClaimModuleAlreadyRegistered() {
        OwnedModule module = new OwnedModule();
        ModuleManager.register(module);
        AddonDescriptor descriptor = new AddonDescriptor(
                ADDON_ID,
                "Test Addon",
                "1.0",
                "",
                List.of(),
                "",
                combatant.client.api.v0.addon.CombatantAddon.API_VERSION,
                "test"
        );
        AddonRegistration registration = new AddonRegistration(descriptor, null, true, AddonStatus.DISCOVERED);
        CombatantAddonContextImpl context = new CombatantAddonContextImpl(registration);

        context.registerModule(module);

        assertTrue(registration.modules.isEmpty());
        assertEquals("module:" + module.name(), AddonManager.moduleProfileOwnerId(module.name()));
        assertTrue(registration.issues.stream().anyMatch(issue -> issue.severity() == AddonIssue.Severity.WARNING
                && "Module registration failed".equals(issue.message())));
    }
}
