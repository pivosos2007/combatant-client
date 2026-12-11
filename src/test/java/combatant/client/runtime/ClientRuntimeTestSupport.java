/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

public final class ClientRuntimeTestSupport {
    private ClientRuntimeTestSupport() {
    }

    public static void resetToBootingWithNoOpServices() {
        ClientRuntime.resetForTest();
        ClientRuntime.setServiceHooksForTest(() -> { }, () -> { });
    }

    public static void resetFully() {
        ClientRuntime.resetForTest();
    }
}
