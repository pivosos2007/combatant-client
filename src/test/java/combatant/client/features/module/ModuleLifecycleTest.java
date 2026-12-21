/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module;

import combatant.client.config.BindSetting;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.KeyBindValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ModuleLifecycleTest {
    @ModuleInfo(id = "test_lifecycle_module", displayName = "Test Lifecycle", category = ModuleCategory.MISC)
    private static final class LifecycleModule extends Module {
    }

    @ModuleInfo(id = "test_failing_module", displayName = "Test Failing", category = ModuleCategory.MISC)
    private static final class FailingModule extends Module {
        @Override
        public void onEnable() {
            throw new IllegalStateException("boom");
        }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModuleLifecycleTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModuleLifecycleTest cleanup");
    }

    @Test
    void enableDisableAndRepeatReportTypedOutcomes() {
        LifecycleModule module = new LifecycleModule();

        MutationResult enable = module.setEnabled(true);
        assertEquals(MutationResult.Outcome.APPLIED, enable.outcome());
        assertNull(enable.reason());
        assertTrue(module.isEnabled());

        MutationResult repeat = module.setEnabled(true);
        assertEquals(MutationResult.Outcome.UNCHANGED, repeat.outcome());
        assertTrue(module.isEnabled());

        MutationResult disable = module.setEnabled(false);
        assertEquals(MutationResult.Outcome.APPLIED, disable.outcome());
        assertFalse(module.isEnabled());
    }

    @Test
    void failingEnableReportsFailureWithIncident() {
        FailingModule module = new FailingModule();

        MutationResult result = module.setEnabled(true);

        assertEquals(MutationResult.Outcome.FAILED, result.outcome());
        assertNotNull(result.reason());
        assertEquals("module.lifecycle_failed", result.reason().code());
        assertNotNull(result.incidentId());
        assertEquals(String.valueOf(ErrorHandler.failure(module).id()), result.incidentId());
        assertFalse(module.isEnabled());
    }

    @ModuleInfo(id = "test_annotated_bind_module", displayName = "Test Annotated Bind", category = ModuleCategory.MISC)
    private static final class AnnotatedBindModule extends Module {
        @BindSetting(mode = BindMode.PRESS)
        private final ActionBind probe = new ActionBind(new KeyBindValue("probe_bind", "NONE"), BindMode.PRESS);
    }

    @ModuleInfo(id = "test_reentrant_module", displayName = "Test Reentrant", category = ModuleCategory.MISC)
    private static final class ReentrantModule extends Module {
        private MutationResult inner;

        @Override
        public void onEnable() {
            inner = setEnabled(false);
        }
    }

    @Test
    void annotatedActionBindFieldIsDiscovered() throws Exception {
        AnnotatedBindModule module = new AnnotatedBindModule();
        var scan = Module.class.getDeclaredMethod("scanAnnotatedSettings");
        scan.setAccessible(true);

        scan.invoke(module);

        try {
            assertNotNull(module.getConfigValue("probe_bind"));
        } finally {
            module.probe.detach();
        }
    }

    @Test
    void reentrantTransitionIsProhibitedAndOuterTransitionApplies() {
        ReentrantModule module = new ReentrantModule();

        MutationResult outer = module.setEnabled(true);

        assertEquals(MutationResult.Outcome.APPLIED, outer.outcome());
        assertNotNull(module.inner);
        assertEquals(MutationResult.Outcome.PROHIBITED, module.inner.outcome());
        assertTrue(module.isEnabled());
        assertEquals(MutationResult.Outcome.APPLIED, module.setEnabled(false).outcome());
    }

    @Test
    void transientSuspendAndRestoreLeavePersistedDesiredStateUntouched() {
        LifecycleModule module = new LifecycleModule();

        assertEquals(MutationResult.Outcome.APPLIED, module.setEnabled(true).outcome());
        assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
        assertEquals(MutationResult.Outcome.APPLIED, module.setRuntimeEnabledTransient(false).outcome());
        assertFalse(module.isEnabled());
        assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
        assertEquals(Boolean.TRUE, module.getConfigValue("enabled").get());
        assertEquals(MutationResult.Outcome.APPLIED, module.setRuntimeEnabledTransient(true).outcome());
        assertTrue(module.isEnabled());
        assertEquals(ModuleActivationSource.MANUAL, module.getActivationSource());
        assertEquals(MutationResult.Outcome.APPLIED, module.setRuntimeEnabledTransient(false).outcome());
        assertFalse(module.isLifecycleEnabled());
    }

    @ModuleInfo(id = "test_configured_source_module", displayName = "Test Configured Source", category = ModuleCategory.MISC)
    private static final class ConfiguredSourceModule extends Module {
        private ModuleActivationSource sourceInEnable;
        private ModuleActivationSource sourceInDisable;

        @Override
        public void onEnable() {
            sourceInEnable = getActivationSource();
        }

        @Override
        public void onDisable() {
            sourceInDisable = getActivationSource();
        }
    }

    @Test
    void startupRestoresEnabledModulesAfterSettingsLoadWithoutRewritingIntent() {
        var enabled = new ConfiguredSourceModule();
        var disabled = new LifecycleModule();
        try {
            enabled.getConfigValue("enabled").fromJson(true);
            enabled.getConfigValue("activation_source").fromJson("manual");
            disabled.getConfigValue("enabled").fromJson(false);
            assertFalse(enabled.isLifecycleEnabled());
            assertNull(enabled.sourceInEnable);

            ModulePersistence.activateConfigured(new Module[]{enabled, disabled});

            assertTrue(enabled.isEnabled());
            assertEquals(ModuleActivationSource.MANUAL, enabled.sourceInEnable);
            assertEquals(Boolean.TRUE, enabled.getConfigValue("enabled").toJson());
            assertFalse(disabled.isLifecycleEnabled());
            assertEquals(Boolean.FALSE, disabled.getConfigValue("enabled").toJson());
        } finally {
            if (enabled.isLifecycleEnabled()) enabled.setRuntimeEnabledTransient(false);
            for (Module module : new Module[]{enabled, disabled}) {
                module.toggleBind().detach();
                ErrorHandler.unregister(module);
            }
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void configuredActivationAssignsSourceBeforeCallbacksWithoutRewritingConfiguredValues() {
        ConfiguredSourceModule module = new ConfiguredSourceModule();
        try {
            module.applyLoadedActivation(true, ModuleActivationSource.CONFIG);
            assertTrue(module.isEnabled());
            assertEquals(ModuleActivationSource.CONFIG, module.getActivationSource());
            assertEquals(ModuleActivationSource.CONFIG, module.sourceInEnable);

            module.applyLoadedActivation(false, ModuleActivationSource.KEYBIND);
            assertFalse(module.isLifecycleEnabled());
            assertEquals(ModuleActivationSource.NONE, module.getActivationSource());
            assertEquals(ModuleActivationSource.NONE, module.sourceInDisable);

            combatant.client.config.values.BooleanValue enabled =
                    (combatant.client.config.values.BooleanValue) module.getConfigValue("enabled");
            combatant.client.config.values.EnumValue<ModuleActivationSource> source =
                    (combatant.client.config.values.EnumValue<ModuleActivationSource>)
                            module.getConfigValue("activation_source");
            assertTrue(enabled.set(true).isApplied());
            assertTrue(source.set(ModuleActivationSource.KEYBIND).isApplied());

            MutationResult result = ModulePersistence.applyConfiguredEnabledState(module);
            assertEquals(MutationResult.Outcome.APPLIED, result.outcome());
            assertTrue(module.isEnabled());
            assertEquals(ModuleActivationSource.KEYBIND, module.getActivationSource());
            assertEquals(ModuleActivationSource.KEYBIND, module.sourceInEnable);
            assertEquals(Boolean.TRUE, enabled.get());
            assertEquals(ModuleActivationSource.KEYBIND, source.get());
        } finally {
            if (module.isLifecycleEnabled()) module.setRuntimeEnabledTransient(false);
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }

    @ModuleInfo(id = "test_failing_enable_module", displayName = "Test Failing Enable", category = ModuleCategory.MISC)
    private static final class FailingEnableModule extends Module {
        @Override
        public void onEnable() {
            throw new IllegalStateException("enable boom");
        }
    }

    @ModuleInfo(id = "test_failing_disable_module", displayName = "Test Failing Disable", category = ModuleCategory.MISC)
    private static final class FailingDisableModule extends Module {
        @Override
        public void onDisable() {
            throw new IllegalStateException("disable cleanup boom");
        }
    }

    @ModuleInfo(id = "test_dup_key_module", displayName = "Test Dup Key", category = ModuleCategory.MISC)
    private static final class DuplicateKeyAnnotatedModule extends Module {
        @combatant.client.config.SettingId("first_id")
        private final combatant.client.config.values.BooleanValue first =
                new combatant.client.config.values.BooleanValue("shared_key", false);
        @combatant.client.config.SettingId("second_id")
        private final combatant.client.config.values.BooleanValue second =
                new combatant.client.config.values.BooleanValue("shared_key", true);
    }

    @Test
    void failedActivationRevertsLifecycleEnabledImmediatelyAndFailedDisableReturnsDistinctReason() {
        FailingEnableModule enableFail = new FailingEnableModule();
        try {
            MutationResult res = enableFail.setEnabled(true);
            assertEquals(MutationResult.Outcome.FAILED, res.outcome());
            assertFalse(enableFail.isLifecycleEnabled());
            assertFalse(enableFail.isEnabled());
        } finally {
            ErrorHandler.unregister(enableFail);
        }

        FailingDisableModule disableFail = new FailingDisableModule();
        try {
            assertEquals(MutationResult.Outcome.APPLIED, disableFail.setEnabled(true).outcome());
            MutationResult res = disableFail.setEnabled(false);
            assertEquals(MutationResult.Outcome.FAILED, res.outcome());
            assertEquals("module.disable_cleanup_failed", res.reason().code());
            assertFalse(disableFail.isLifecycleEnabled());
            assertEquals(FailureIsolation.Cleanup.FAILED, FailureIsolation.cleanupState(disableFail));
            assertFalse(FailureIsolation.canRetryModule(disableFail));
        } finally {
            FailureIsolation.unregister(disableFail);
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<Object> declaredDefs(Module module) throws Exception {
        var field = Module.class.getDeclaredField("declaredSettingDefs");
        field.setAccessible(true);
        return (java.util.List<Object>) field.get(module);
    }

    @Test
    void atomicScanAnnotatedSettingsRejectsDuplicatePersistedKeyWithZeroPartialRegistrations() throws Exception {
        DuplicateKeyAnnotatedModule module = new DuplicateKeyAnnotatedModule();
        var scan = Module.class.getDeclaredMethod("scanAnnotatedSettings");
        scan.setAccessible(true);

        var ex = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> scan.invoke(module));
        assertTrue(ex.getCause() instanceof IllegalStateException);
        assertTrue(declaredDefs(module).isEmpty());
        assertFalse(module.first.owner() != null || module.second.owner() != null);
    }

    @ModuleInfo(id = "test_bind_rollback_module", displayName = "Test Bind Rollback", category = ModuleCategory.MISC)
    private static final class BindRollbackModule extends Module {
        @BindSetting(mode = BindMode.PRESS)
        private final ActionBind first = new ActionBind(new KeyBindValue("first_action", "A"), BindMode.PRESS);
        @BindSetting(mode = BindMode.PRESS)
        private final ActionBind colliding = new ActionBind(new KeyBindValue("colliding_action", "B"), BindMode.PRESS);
    }

    @Test
    void atomicScanAnnotatedSettingsRollsBackAttachedActionBindOnCollision() throws Exception {
        BindRollbackModule module = new BindRollbackModule();
        ActionBind blocker = new ActionBind(new KeyBindValue("blocker", "C"), BindMode.PRESS);
        String collidingId = module.name() + ":colliding_action";
        String firstId = module.name() + ":first_action";
        assertEquals(MutationResult.Outcome.APPLIED,
                blocker.attach(combatant.client.input.CombatantInput.bindings(), collidingId).outcome());
        try {
            var scan = Module.class.getDeclaredMethod("scanAnnotatedSettings");
            scan.setAccessible(true);
            var ex = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> scan.invoke(module));
            assertTrue(ex.getCause() instanceof IllegalStateException);
            assertFalse(module.first.isAttached());
            assertFalse(module.colliding.isAttached());
            assertTrue(combatant.client.input.CombatantInput.bindings().canReplaceOwned(new Object(), firstId));
            assertTrue(declaredDefs(module).isEmpty());
        } finally {
            blocker.detach();
            module.first.detach();
            module.colliding.detach();
        }
    }
}
