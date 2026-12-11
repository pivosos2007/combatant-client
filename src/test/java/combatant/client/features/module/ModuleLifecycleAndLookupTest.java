/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.api.v0.module.CombatantModuleExtension;
import combatant.client.api.v0.module.ModuleExtensionContext;
import combatant.client.config.ListPickerMode;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.SetValue;
import combatant.client.runtime.ClientRuntime;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ModuleLifecycleAndLookupTest {

    @BeforeAll
    static void activateRuntime() {
        ClientRuntime.markActive("ModuleLifecycleAndLookupTest");
    }

    @ModuleInfo(
            id = "test_lazy_module",
            displayName = "Test Lazy Module",
            category = ModuleCategory.MISC,
            listed = false
    )
    static final class TestLazyModule extends Module {
        final BooleanValue persistedFlag = bool("persisted_flag", false);
        final SetValue transientList = new SetValue("transient_list");

        TestLazyModule() {
            setting(SettingDef.textList("transient_list", transientList, ListPickerMode.TEXT).persisted(false));
        }
    }

    @ModuleInfo(
            id = "test_extension_rollback_module",
            displayName = "Test Extension Rollback Module",
            category = ModuleCategory.MISC,
            listed = false
    )
    static final class TestExtensionRollbackModule extends Module {
    }

    @Test
    void moduleConfigAndLegacyLoadDoNotInstantiateGuiSettings() throws Exception {
        TestLazyModule module = new TestLazyModule();
        module.postInit();

        Field settingsField = Module.class.getDeclaredField("settings");
        settingsField.setAccessible(true);
        assertNull(settingsField.get(module), "GUI Setting widgets must remain uninitialized after postInit()");

        List<ConfigValue<?>> first = module.getConfigValues();
        List<ConfigValue<?>> second = module.getConfigValues();
        assertSame(first, second, "getConfigValues() must return a cached list");
        assertThrows(UnsupportedOperationException.class, () -> first.add(new BooleanValue("x", false)));

        assertTrue(first.contains(module.persistedFlag), "Persisted setting must appear in getConfigValues()");
        assertFalse(first.contains(module.transientList), "Non-persisted SettingDef must be excluded from getConfigValues()");
        assertFalse(module.isListedInModulesTab());

        module.applyLegacySettings(Map.of("persisted_flag", true, "bind", "G"));
        assertTrue(module.persistedFlag.get());
        assertEquals("G", module.getBindValue().get());
        assertNull(settingsField.get(module), "Legacy config load must not materialize GUI Setting widgets");

        assertSame(module, Modules.get(TestLazyModule.class));
        assertSame(module, Modules.get("test_lazy_module"));
        assertFalse(Modules.enabled(TestLazyModule.class));
    }

    @Test
    void moduleExtensionRegistrationDoesNotLeakOnException() {
        TestExtensionRollbackModule module = new TestExtensionRollbackModule();
        module.postInit();

        AtomicInteger beforeEnableCalls = new AtomicInteger();
        CombatantModuleExtension failingExtension = new CombatantModuleExtension() {
            @Override
            public void onRegister(ModuleExtensionContext ctx) {
                throw new IllegalStateException("Simulated registration failure");
            }

            @Override
            public boolean beforeEnable(Module m) {
                beforeEnableCalls.incrementAndGet();
                return false;
            }
        };

        assertFalse(ModuleExtensionManager.register("test_addon", "test_extension_rollback_module", failingExtension));
        assertTrue(ModuleExtensionManager.beforeEnable(module));
        assertEquals(0, beforeEnableCalls.get(), "Failed extension must not remain registered");
    }

    @Test
    void colorListAndCooldownRulesNotifySubscribersOnFromJson() {
        RGBAColorValue defaultColor = new RGBAColorValue("default_color", "#FFFFFFFF");
        ColorListValue colorList = new ColorListValue("colors", Set.of(), defaultColor);
        AtomicInteger colorNotifications = new AtomicInteger();
        colorList.subscribe(v -> colorNotifications.incrementAndGet());

        colorList.fromJson(Map.of("minecraft:diamond_ore", "#FF00FFFF"));
        assertEquals(1, colorNotifications.get());
        assertTrue(colorList.get().contains("minecraft:diamond_ore"));

        ItemCooldownRulesValue rules = new ItemCooldownRulesValue("rules", Map.of());
        AtomicInteger rulesNotifications = new AtomicInteger();
        rules.subscribe(v -> rulesNotifications.incrementAndGet());

        rules.fromJson(Map.of("minecraft:ender_pearl", Map.of("cooldownTicks", 20)));
        assertEquals(1, rulesNotifications.get());
        assertTrue(rules.getItemIds().contains("minecraft:ender_pearl"));
    }
}
