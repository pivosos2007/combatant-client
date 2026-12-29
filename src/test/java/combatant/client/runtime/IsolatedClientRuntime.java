/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/** Isolates tests that change the process-wide runtime without starting client services. */
public abstract class IsolatedClientRuntime {
    @BeforeEach
    protected final void resetRuntime() {
        ClientRuntime.resetForTest();
        ClientRuntime.setServiceHooksForTest(() -> {}, () -> {});
    }

    @AfterEach
    protected final void restoreRuntime() {
        ClientRuntime.resetForTest();
    }

    protected final void beginShutdownWithoutDevice() {
        ClientRuntime.beginShutdown("test shutdown", () -> {});
    }
}
