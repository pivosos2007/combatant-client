/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module;

import combatant.client.config.model.MutationResult;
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
}
