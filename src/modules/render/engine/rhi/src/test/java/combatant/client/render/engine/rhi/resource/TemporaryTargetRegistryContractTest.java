/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Characterizes the currently integrated ordinary temporary-borrow behavior. These assertions
 * document the open accounting/ownership limitations on that unused facade; they must be revised
 * together with the API decision and any accompanying lifecycle fix.
 */
final class TemporaryTargetRegistryContractTest {
    @Test
    void ordinaryReleaseQueuesTargetWithoutReleasingLedgerBorrow() {
        var registry = new TemporaryTargetRegistry<Object>();
        var ledger = new FramebufferMemoryLedger<Object>();
        var target = new Object();
        ledger.register(target, 32);
        registry.recordBorrowed(target, "RGBA8_UNORM|false|8x8|owner");
        assertTrue(registry.release(target, "RGBA8_UNORM|false|8x8|owner"));

        FramebufferMemorySnapshot snapshot = ledger.snapshot();
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 32), snapshot.active());
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), snapshot.reusable());

        assertSame(target, registry.poll("RGBA8_UNORM|false|8x8|owner"));
        IllegalStateException rejected = assertThrows(IllegalStateException.class, () -> ledger.activate(target));
        assertEquals("Expected target state REUSABLE, got ACTIVE", rejected.getMessage());
    }

    @Test
    void foreignIdentityIsAcceptedAndDestroyedUnderFallbackKey() {
        var registry = new TemporaryTargetRegistry<Object>();
        var foreign = new Object();
        assertTrue(registry.release(foreign, "unknown|8x8|owner"));
        assertFalse(registry.release(foreign, "unknown|8x8|owner"));
        assertEquals(1, registry.queuedCount());
        assertSame(foreign, registry.poll("unknown|8x8|owner"));

        var borrowed = new Object();
        var duplicate = new Object();
        registry.recordBorrowed(duplicate, "key");
        assertTrue(registry.release(duplicate, "fallback"));
        assertFalse(registry.release(duplicate, "fallback"));
        registry.recordBorrowed(borrowed, "borrowed-key");

        List<Object> destroyed = new ArrayList<>();
        registry.closeAll(destroyed::add);
        assertTrue(destroyed.contains(borrowed));
        assertFalse(registry.release(borrowed, "fallback"));
        assertEquals(1, destroyed.stream().filter(candidate -> candidate == borrowed).count());
    }
}
