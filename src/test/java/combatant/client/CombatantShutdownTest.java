/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class CombatantShutdownTest {

    @Test
    void continuesSubsequentStepsWhenEarlierStepThrowsRuntimeException() {
        assertFalse(ClientShutdown.step(false, "failing", () -> {
            throw new IllegalStateException("simulated failure");
        }));
        AtomicBoolean executed = new AtomicBoolean();
        assertTrue(ClientShutdown.step(false, "next", () -> executed.set(true)));
        assertTrue(executed.get());
    }

    @Test
    void propagatesFatalError() {
        AssertionError thrown = assertThrows(AssertionError.class, () ->
                ClientShutdown.step(false, "error", () -> { throw new AssertionError("fatal"); }));
        assertEquals("fatal", thrown.getMessage());
    }

    @Test
    void missingNativeLibraryDoesNotAbortCrashCleanup() {
        assertFalse(ClientShutdown.step(true, "native", () -> { throw new UnsatisfiedLinkError(); }));
    }
}
