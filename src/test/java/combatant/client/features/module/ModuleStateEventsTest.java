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

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleStateEventsTest {
    @ModuleInfo(id = "test_state_events_module", displayName = "Test State Events", category = ModuleCategory.MISC)
    private static final class StateEventsModule extends Module {
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModuleStateEventsTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModuleStateEventsTest cleanup");
    }

    @Test
    void listenerSeesTransitionsAndScopedSuppression() throws Exception {
        StateEventsModule module = new StateEventsModule();
        List<String> events = new ArrayList<>();
        AutoCloseable registration = ModuleStateEvents.addListener((changed, enabled) ->
                events.add(changed.name() + ":" + enabled + ":" + ModuleStateEvents.isToggleSoundSuppressed()));
        try {
            module.setEnabled(true);
            ModuleStateEvents.runWithToggleSoundSuppressed(() -> module.setEnabled(false));
            ModuleStateEvents.runWithoutNotifications(() -> module.setEnabled(true));
            ModuleStateEvents.runSilentConfigApply(() -> module.setEnabled(false));
            assertEquals(List.of(
                    "test_state_events_module:true:false",
                    "test_state_events_module:false:true"
            ), events);
            assertFalse(ModuleStateEvents.isToggleSoundSuppressed());
            registration.close();
            module.setEnabled(true);
            assertEquals(2, events.size(), "closed listener must not receive further changes");
        } finally {
            registration.close();
            module.toggleBind().detach();
            if (module.isLifecycleEnabled()) module.setRuntimeEnabledTransient(false);
            ErrorHandler.unregister(module);
        }
    }

    @Test
    void failingListenerIsContainedAndDoesNotBlockOtherListeners() throws Exception {
        StateEventsModule module = new StateEventsModule();
        List<Boolean> received = new ArrayList<>();
        AutoCloseable broken = ModuleStateEvents.addListener((changed, enabled) -> {
            throw new IllegalStateException("listener failure");
        });
        AutoCloseable healthy = ModuleStateEvents.addListener((changed, enabled) -> received.add(enabled));
        try {
            assertEquals(MutationResult.Outcome.APPLIED, module.setEnabled(true).outcome());
            assertTrue(module.isEnabled());
            assertEquals(List.of(true), received);
        } finally {
            broken.close();
            healthy.close();
            module.toggleBind().detach();
            if (module.isLifecycleEnabled()) module.setRuntimeEnabledTransient(false);
            ErrorHandler.unregister(module);
        }
    }
}
