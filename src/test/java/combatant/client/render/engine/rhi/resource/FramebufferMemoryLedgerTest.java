/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class FramebufferMemoryLedgerTest {
    @Test
    void tracksPhysicalAllocationAcrossFrameReuseAndRetirement() {
        var ledger = new FramebufferMemoryLedger<Object>();
        var target = new Object();
        ledger.register(target, 64);
        assertEquals(new FramebufferMemorySnapshot.Usage(1, 64), ledger.snapshot().active());
        ledger.pin(target);
        assertEquals(64, ledger.snapshot().pinned().bytes());
        assertThrows(IllegalStateException.class, () -> ledger.activate(target));
        ledger.reclaim(target);
        assertEquals(64, ledger.snapshot().reusable().bytes());
        ledger.activate(target);
        assertEquals(1, ledger.snapshot().reservedTargets());
        ledger.retire(target);
        assertEquals(64, ledger.snapshot().retired().bytes());
        assertEquals(64, ledger.snapshot().reservedBytes());
        ledger.closed(target);
        assertEquals(0, ledger.snapshot().reservedBytes());
    }

    @Test
    void identityAndBorrowLifetimeAreIndependent() {
        var ledger = new FramebufferMemoryLedger<String>();
        var first = new String("target");
        var second = new String("target");
        ledger.register(first, 32);
        ledger.register(second, 128);
        assertThrows(IllegalStateException.class, () -> ledger.register(first, 1));
        ledger.releaseBorrow(first);
        ledger.pin(second);
        assertEquals(32, ledger.snapshot().reusable().bytes());
        assertEquals(128, ledger.snapshot().pinned().bytes());
        ledger.retire(second);
        assertEquals(160, ledger.snapshot().reservedBytes());
        ledger.closed(second);
        ledger.activate(first);
        assertEquals(32, ledger.snapshot().active().bytes());
    }

    @Test
    void estimatesColorDepthAndActualSampleMultiplicity() {
        assertEquals(32, FramebufferMemoryLedger.estimateBytes(4, 2, 1, GpuFormat.RGBA8_UNORM, false));
        assertEquals(64, FramebufferMemoryLedger.estimateBytes(4, 2, 1, GpuFormat.RGBA8_UNORM, true));
        assertEquals(384, FramebufferMemoryLedger.estimateBytes(4, 2, 4, GpuFormat.RGBA16_FLOAT, true));
        assertThrows(IllegalArgumentException.class,
                () -> FramebufferMemoryLedger.estimateBytes(0, 2, 4, GpuFormat.RGBA8_UNORM, false));
    }

    @Test
    void combinesSeparatePoolsWithoutCountingReusedTargetsTwice() {
        var single = new FramebufferMemoryLedger<Object>();
        var multi = new FramebufferMemoryLedger<Object>();
        var a = new Object();
        var b = new Object();
        single.register(a, 100);
        multi.register(b, 400);
        multi.pin(b);
        var combined = single.snapshot().plus(multi.snapshot());
        assertEquals(2, combined.reservedTargets());
        assertEquals(500, combined.reservedBytes());
        assertEquals(400, combined.pinned().bytes());
        assertEquals(100, combined.active().bytes());
    }
}
