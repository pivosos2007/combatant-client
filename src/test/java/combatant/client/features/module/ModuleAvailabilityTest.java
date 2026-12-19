/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.model.Reason;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModuleAvailabilityTest {
    @ModuleInfo(id = "test_availability_module", displayName = "Test Availability", category = ModuleCategory.MISC)
    private static final class AvailabilityModule extends Module {
        private Reason reason;
        private boolean broken;

        @Override
        protected Reason getUnavailabilityReason() {
            if (broken) throw new IllegalStateException("availability predicate failed");
            return reason;
        }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModuleAvailabilityTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModuleAvailabilityTest cleanup");
    }

    @Test
    void availabilityUsesTypedReasonAndFailsClosed() {
        AvailabilityModule module = new AvailabilityModule();
        try {
            module.reason = Reason.of("combatant.error.module.autobed.nether_end_only");
            assertFalse(module.isAvailable());
            assertEquals("combatant.error.module.autobed.nether_end_only", module.availabilityReason().code());

            module.reason = null;
            assertTrue(module.isAvailable());
            assertNull(module.availabilityReason());

            module.broken = true;
            Reason failure = module.availabilityReason();
            assertEquals("combatant.error.module.availability_failed", failure.code());
            assertFalse(module.isAvailable());
        } finally {
            module.toggleBind().detach();
            ErrorHandler.unregister(module);
        }
    }
}
