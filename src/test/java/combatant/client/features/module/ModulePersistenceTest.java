/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModulePersistenceTest {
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
            ModulePersistence.applyLegacySettings(module, Map.of(
                    "flag", true,
                    "show_in_active_modules", false,
                    "bind", "R"
            ));
            assertTrue(module.getConfigValue("test_persistence_flag") instanceof BooleanValue value && value.get());
            assertFalse(module.isShownInModuleList());
            assertEquals("R", module.toggleBind().serialized());
            assertTrue(module.hookCalled.get());
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }
}
