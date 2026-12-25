/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.runtime.error;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FailureRegistryFastPathTest {
    @Test
    void emptyAndActiveSnapshotTransitionsMatchAcrossAllHotReaders() {
        FailureRegistry registry = new FailureRegistry();
        Object key = new Object();
        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(key));
        assertFalse(registry.blocked(key));
        assertTrue(registry.healthy(key));
        assertFalse(registry.current(key, 1L));

        FailureRegistry.Failure reported = registry.report(
                key, FailureRegistry.Scope.COMPONENT, "owner", "comp", "tick", new IllegalStateException("boom"));
        assertTrue(registry.hasActiveFailures());
        assertEquals(reported, registry.snapshot(key));
        assertTrue(registry.blocked(key));
        assertFalse(registry.healthy(key));
        assertTrue(registry.current(key, reported.id()));
        assertFalse(registry.current(key, reported.id() + 1L));

        assertNotNull(registry.quarantine(key));
        assertNotNull(registry.beginRecovery(key));
        assertTrue(registry.recovered(key));

        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(key));
        assertFalse(registry.blocked(key));
        assertTrue(registry.healthy(key));
        assertFalse(registry.current(key, reported.id()));

        FailureRegistry.Failure second = registry.report(
                key, FailureRegistry.Scope.MODULE, "owner", "mod", "frame", new IllegalArgumentException("bad"));
        assertTrue(registry.hasActiveFailures());
        assertEquals(second, registry.forget(key));
        assertFalse(registry.hasActiveFailures());
        assertNull(registry.snapshot(key));
        assertTrue(registry.healthy(key));

        // Empty-queue fast path on FailureIsolation.drain() must return safely with no Minecraft instance.
        FailureIsolation.drain();
    }
}
