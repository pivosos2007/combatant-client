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
 * Verifies ordinary temporary-borrow ownership and ledger transitions: a normal return releases
 * the borrow, compatible polling reactivates the returned target, and foreign/repeated/late
 * returns never queue or destroy unowned identities.
 */
final class TemporaryTargetRegistryContractTest {
    @Test
    void ordinaryReleaseQueuesTargetAndReleasesLedgerBorrowForReuse() {
        var registry = new TemporaryTargetRegistry<Object>();
        var ledger = new FramebufferMemoryLedger<Object>();
        var target = new Object();
        ledger.register(target, 32);
        registry.recordBorrowed(target, "RGBA8_UNORM|false|8x8|owner");
        assertEquals(1, registry.borrowedCount());
        assertEquals(0, registry.queuedCount());

        assertTrue(registry.release(target));
        assertFalse(registry.release(target));
        assertFalse(registry.release(target, "ignored-fallback"));
        assertEquals(0, registry.borrowedCount());
        assertEquals(1, registry.queuedCount());
        ledger.releaseBorrow(target);
        FramebufferMemorySnapshot returned = ledger.snapshot();
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), returned.active());
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 32), returned.reusable());

        assertSame(target, registry.poll("RGBA8_UNORM|false|8x8|owner"));
        assertEquals(0, registry.queuedCount());
        assertEquals(1, registry.borrowedCount());
        ledger.activate(target);
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 32), ledger.snapshot().active());
        assertEquals(new FramebufferMemorySnapshot.Usage(0, 0), ledger.snapshot().reusable());
    }

    @Test
    void foreignAndImportedTargetsAreRejectedWithoutQueueingOrDestruction() {
        var registry = new TemporaryTargetRegistry<Object>();
        var foreign = new Object();
        assertFalse(registry.release(foreign));
        assertFalse(registry.release(foreign, "unknown|8x8|owner"));
        assertFalse(registry.release(null));
        assertEquals(0, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());
        assertNull(registry.poll("unknown|8x8|owner"));

        List<Object> destroyed = new ArrayList<>();
        registry.closeAll(destroyed::add);
        assertTrue(destroyed.isEmpty());
        assertFalse(registry.release(foreign));
        assertFalse(registry.release(foreign, "unknown|8x8|owner"));
        assertEquals(0, registry.queuedCount());
    }

    @Test
    void repeatedAndLateReturnsAfterCloseAllAreIgnoredWithoutDoubleDestroy() {
        var registry = new TemporaryTargetRegistry<Object>();
        var returned = new Object();
        var borrowed = new Object();
        var duplicate = new Object();
        registry.recordBorrowed(returned, "key-a");
        assertTrue(registry.release(returned));
        assertFalse(registry.release(returned));
        registry.recordBorrowed(borrowed, "key-b");
        registry.recordBorrowed(duplicate, "key-b");
        assertEquals(1, registry.queuedCount());
        assertEquals(2, registry.borrowedCount());

        long generation = registry.generation();
        List<Object> destroyed = new ArrayList<>();
        registry.closeAll(destroyed::add);
        assertEquals(generation + 1, registry.generation());
        assertEquals(3, destroyed.size());
        assertTrue(destroyed.contains(returned));
        assertTrue(destroyed.contains(borrowed));
        assertTrue(destroyed.contains(duplicate));
        assertEquals(1, destroyed.stream().filter(target -> target == returned).count());
        assertEquals(0, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());

        assertFalse(registry.release(returned));
        assertFalse(registry.release(borrowed));
        assertFalse(registry.release(duplicate));
        assertFalse(registry.release(borrowed, "fallback"));
        assertEquals(0, registry.queuedCount());
        registry.closeAll(destroyed::add);
        assertEquals(generation + 2, registry.generation());
        assertEquals(3, destroyed.size());
    }

    @Test
    void restoreAndDiscardPreserveUniqueOwnershipAndQueueOrder() {
        var registry = new TemporaryTargetRegistry<Object>();
        var first = new Object();
        var second = new Object();
        registry.recordBorrowed(first, "key");
        assertTrue(registry.release(first));
        assertSame(first, registry.poll("key"));
        assertTrue(registry.restoreBorrowed(first));
        registry.recordBorrowed(second, "key");
        assertTrue(registry.restoreBorrowed(second));
        assertFalse(registry.restoreBorrowed(null));
        assertFalse(registry.restoreBorrowed(new Object()));
        assertSame(second, registry.poll("key"));
        assertSame(first, registry.poll("key"));

        assertTrue(registry.discardBorrowed(second));
        assertFalse(registry.discardBorrowed(second));
        assertFalse(registry.discardBorrowed(null));
        assertEquals(1, registry.borrowedCount());
        assertEquals(0, registry.queuedCount());
    }

    @Test
    void recordBorrowedRejectsIdentitiesAlreadyOwnedByTheRegistry() {
        var registry = new TemporaryTargetRegistry<Object>();
        var target = new Object();
        registry.recordBorrowed(target, "key");
        assertTrue(registry.isBorrowed(target));
        assertThrows(IllegalStateException.class, () -> registry.recordBorrowed(target, "other"));
        assertTrue(registry.release(target));
        assertFalse(registry.isBorrowed(target));
        assertThrows(IllegalStateException.class, () -> registry.recordBorrowed(target, "key"));
        assertEquals(1, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());
    }

    @Test
    void closeAllContinuesPastReleaserFailureAndClearsOwnership() {
        var registry = new TemporaryTargetRegistry<String>();
        registry.recordBorrowed("pooled-bad", "k1");
        assertTrue(registry.release("pooled-bad"));
        registry.recordBorrowed("borrowed-good", "k2");

        List<String> attempted = new ArrayList<>();
        registry.closeAll(target -> {
            attempted.add(target);
            if ("pooled-bad".equals(target)) throw new IllegalStateException("destroy boom");
        });

        assertEquals(List.of("pooled-bad", "borrowed-good"), attempted);
        assertEquals(0, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());
        assertFalse(registry.release("pooled-bad"));
        assertFalse(registry.release("borrowed-good"));
    }
}
