/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import combatant.client.api.v0.module.CombatantModuleExtension;
import combatant.client.api.v0.module.ModuleExtensionContext;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AddonLifecycleTest {
    private static final String ADDON_ID = "test_addon_lifecycle";

    @ModuleInfo(id = "test_addon_extension_target", displayName = "Test Extension Target", category = ModuleCategory.MISC)
    private static final class ExtensionTargetModule extends Module {
    }

    @ModuleInfo(id = "test_addon_owned_module", displayName = "Test Owned Module", category = ModuleCategory.MISC)
    private static final class OwnedModule extends Module {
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
        CombatantModuleExtension failing = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext context) {
                throw new IllegalStateException("registration failed");
            }
        };

        assertFalse(ModuleExtensionManager.register(ADDON_ID, module.name(), failing));

        Field extensionsField = ModuleExtensionManager.class.getDeclaredField("EXTENSIONS");
        extensionsField.setAccessible(true);
        Map<?, ?> extensions = (Map<?, ?>) extensionsField.get(null);
        assertFalse(extensions.containsKey(module.name()));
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
