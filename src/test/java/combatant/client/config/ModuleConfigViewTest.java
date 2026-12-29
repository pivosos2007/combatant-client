/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.BooleanValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleText;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleConfigViewTest {

    @ModuleInfo(id = "test_config_view", displayName = "Test Config View",
            description = "module.test_config_view.description", category = ModuleCategory.MISC)
    private static final class Probe extends Module {
        @SettingId("probe_flag")
        private final BooleanValue flag = new BooleanValue("test_config_view_flag", false);
    }

    @Test
    void viewDelegatesModulePersistenceIdentityDeclarationsAndAliases() {
        Probe module = new Probe();
        try {
            ModuleConfigView view = ModuleConfigView.of(module);
            assertTrue(view instanceof JsonConfigObject);
            assertSame(module, view.module());
            assertEquals(module.getConfigName(), view.getConfigName());
            assertSame(module.getConfigValues(), view.getConfigValues());
            assertSame(module.getSettingDefs(), view.getSettingDefs());
            assertEquals(List.of("show_in_active_modules"),
                    view.getLegacyValueNames("show_in_module_list"));
            assertEquals(List.of(), view.getLegacyValueNames("probe_flag"));
            assertNull(ModuleConfigView.of(null));
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }

    @Test
    void moduleTextAdapterResolvesFallbackAndUntranslatedDescription() {
        Probe module = new Probe();
        try {
            assertEquals("Test Config View", ModuleText.displayName(module));
            assertEquals("module.test_config_view.description", module.descriptionKey());
            assertEquals("", ModuleText.description(module));
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }

    @Test
    void moduleNoLongerExposesConfigPersistenceInterfaces() {
        Class<?> type = Module.class;
        for (Class<?> contract : new Class<?>[]{ConfigObject.class, ConfigNameProvider.class,
                SettingDefProvider.class, ConfigValueAliasProvider.class, SettingOwner.class}) {
            assertTrue(!contract.isAssignableFrom(type), "Module must not implement " + contract.getSimpleName());
        }
        assertTrue(Files.exists(Path.of(
                "src/main/java/combatant/client/features/module/ModuleSettingOwner.java")));
        assertThrows(NoSuchMethodException.class, () -> type.getDeclaredMethod("getDisplayName"));
        assertThrows(NoSuchMethodException.class, () -> type.getDeclaredMethod("getDescription"));
    }
}
