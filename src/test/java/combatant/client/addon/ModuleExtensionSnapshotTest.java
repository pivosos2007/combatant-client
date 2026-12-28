/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import combatant.client.api.v0.module.CombatantModuleExtension;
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
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleExtensionSnapshotTest {
    private static final String ADDON_A = "test_extension_snapshot_addon_a";
    private static final String ADDON_B = "test_extension_snapshot_addon_b";

    @ModuleInfo(id = "test_extension_snapshot_module", displayName = "Test Extension Snapshot",
            category = ModuleCategory.MISC)
    private static final class SnapshotModule extends Module { }

    @ModuleInfo(id = "test_extension_snapshot_removal_module", displayName = "Test Extension Snapshot Removal",
            category = ModuleCategory.MISC)
    private static final class RemovalSnapshotModule extends Module { }

    @ModuleInfo(id = "test_extension_snapshot_hookless_module", displayName = "Test Extension Snapshot Hookless",
            category = ModuleCategory.MISC)
    private static final class HooklessSnapshotModule extends Module { }

    @ModuleInfo(id = "test_extension_snapshot_tick_module", displayName = "Test Extension Snapshot Tick",
            category = ModuleCategory.MISC)
    private static final class TickSnapshotModule extends Module {
        @Override public void onTick() { }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModuleExtensionSnapshotTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        ModuleExtensionManager.unregisterAddon(ADDON_A);
        ModuleExtensionManager.unregisterAddon(ADDON_B);
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModuleExtensionSnapshotTest cleanup");
    }

    @Test
    void extensionSnapshotsUpdateOnRegisterAndUnregister() {
        SnapshotModule module = new SnapshotModule();
        ModuleManager.register(module);
        try {
            assertFalse(ModuleExtensionManager.hasExtensions(null));
            assertFalse(ModuleExtensionManager.hasExtensions(module));
            assertTrue(ModuleExtensionManager.beforeTick(module));
            assertTrue(ModuleExtensionManager.beforeFrame(module, 0.5f));

            int initialCount = ModuleExtensionManager.count();
            assertTrue(ModuleExtensionManager.register(ADDON_A, module.name().toUpperCase(Locale.ROOT),
                    new CombatantModuleExtension() { }));
            assertTrue(ModuleExtensionManager.hasExtensions(module));
            assertEquals(initialCount + 1, ModuleExtensionManager.count());

            assertTrue(ModuleExtensionManager.register(ADDON_B, module.name(),
                    new CombatantModuleExtension() { }));
            assertTrue(ModuleExtensionManager.hasExtensions(module));
            assertEquals(initialCount + 2, ModuleExtensionManager.count());

            assertEquals(1, ModuleExtensionManager.unregisterAddon(ADDON_A));
            assertTrue(ModuleExtensionManager.hasExtensions(module),
                    "A remaining addon extension must keep the cached snapshot populated");
            assertEquals(initialCount + 1, ModuleExtensionManager.count());

            assertEquals(1, ModuleExtensionManager.unregisterAddon(ADDON_B));
            assertFalse(ModuleExtensionManager.hasExtensions(module),
                    "Removing the last extension must clear the cached snapshot");
            assertEquals(initialCount, ModuleExtensionManager.count());
            assertTrue(ModuleExtensionManager.beforeTick(module));
            ModuleExtensionManager.afterTick(module);
            assertTrue(ModuleExtensionManager.beforeFrame(module, 0.5f));
            ModuleExtensionManager.afterFrame(module, 0.5f);
        } finally {
            ModuleExtensionManager.unregisterAddon(ADDON_A);
            ModuleExtensionManager.unregisterAddon(ADDON_B);
            module.toggleBind().detach();
        }
    }

    @Test
    void moduleTargetedUnregisterClearsCachedSnapshot() {
        RemovalSnapshotModule module = new RemovalSnapshotModule();
        ModuleManager.register(module);
        try {
            assertTrue(ModuleExtensionManager.register(ADDON_A, module.name(),
                    new CombatantModuleExtension() { }));
            assertTrue(ModuleExtensionManager.hasExtensions(module));
            assertEquals(1, ModuleExtensionManager.unregisterModule(module));
            assertFalse(ModuleExtensionManager.hasExtensions(module));
        } finally {
            ModuleExtensionManager.unregisterModule(module);
            module.toggleBind().detach();
        }
    }

    @Test
    void moduleManagerMarksOnlyModulesWithExtensionsForHookDispatch() throws Exception {
        HooklessSnapshotModule hookless = new HooklessSnapshotModule();
        TickSnapshotModule tick = new TickSnapshotModule();
        ModuleManager.register(hookless);
        ModuleManager.register(tick);
        try {
            int tickIndex = indexOf(snapshotModules("tickSubscribers"), tick);
            assertTrue(tickIndex >= 0);
            assertFalse(snapshotFlags("tickExtensionHooks")[tickIndex],
                    "Modules without extensions must bypass extension hooks");
            assertFalse(contains(snapshotModules("tickSubscribers"), hookless));

            assertTrue(ModuleExtensionManager.register(ADDON_A, hookless.name(), new CombatantModuleExtension() { }));
            Module[] tickSubscribers = snapshotModules("tickSubscribers");
            boolean[] tickFlags = snapshotFlags("tickExtensionHooks");
            int hookIndex = indexOf(tickSubscribers, hookless);
            assertTrue(hookIndex >= 0);
            assertTrue(tickFlags[hookIndex]);
            int tickIndexAfter = indexOf(tickSubscribers, tick);
            assertTrue(tickIndexAfter >= 0);
            assertFalse(tickFlags[tickIndexAfter]);

            Module[] frameSubscribers = snapshotModules("frameSubscribers");
            boolean[] frameFlags = snapshotFlags("frameExtensionHooks");
            int frameIndex = indexOf(frameSubscribers, hookless);
            assertTrue(frameIndex >= 0);
            assertTrue(frameFlags[frameIndex]);

            assertEquals(1, ModuleExtensionManager.unregisterAddon(ADDON_A));
            assertFalse(contains(snapshotModules("tickSubscribers"), hookless));
            assertFalse(contains(snapshotModules("frameSubscribers"), hookless));
        } finally {
            ModuleExtensionManager.unregisterAddon(ADDON_A);
            hookless.toggleBind().detach();
            tick.toggleBind().detach();
        }
    }

    private static Module[] snapshotModules(String fieldName) throws Exception {
        Field field = ModuleManager.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (Module[]) field.get(null);
    }

    private static boolean[] snapshotFlags(String fieldName) throws Exception {
        Field field = ModuleManager.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (boolean[]) field.get(null);
    }

    private static int indexOf(Module[] modules, Module expected) {
        for (int i = 0; i < modules.length; i++) {
            if (modules[i] == expected) return i;
        }
        return -1;
    }

    private static boolean contains(Module[] modules, Module expected) {
        return indexOf(modules, expected) >= 0;
    }
}
