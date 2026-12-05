/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GpuClockCalibrationTest {
    private static GpuClockCalibration anchor(long ticks, long cpuNanos) {
        return new GpuClockCalibration(ticks, cpuNanos, 100, "test-clock");
    }

    @Test void bracketedTicksInterpolateWithoutChangingRawTimestampDuration() {
        var a = anchor(10_000_000, 20_000_000);
        var b = anchor(20_000_000, 30_001_000);
        var mapped = GpuClockCalibration.map(a, b, 12_000_000, 16_000_000, 64, 1, 31_000_000);
        assertEquals(22_000_200L, mapped.begin());
        assertEquals(26_000_600L, mapped.end());
        assertEquals(1_000L, mapped.anchorDeltaNanos());
        assertTrue(mapped.status().startsWith("two-anchor"));
    }

    @Test void wrappedCounterRetainsRelativeTickOrder() {
        var a = anchor(0xfffffff0L, 10_000);
        var b = anchor(0x20, 10_048);
        var mapped = GpuClockCalibration.map(a, b, 0xfffffff8L, 0x10, 32, 1, 10_100);
        assertEquals(10_008L, mapped.begin());
        assertEquals(10_032L, mapped.end());
        assertEquals(0L, mapped.anchorDeltaNanos());
    }

    @Test void excessiveDisagreementRejectsAlignmentButReportsDelta() {
        var a = anchor(10_000_000, 20_000_000);
        var b = anchor(20_000_000, 32_000_000);
        var mapped = GpuClockCalibration.map(a, b, 12_000_000, 16_000_000, 64, 1, 33_000_000);
        assertNull(mapped.begin());
        assertNull(mapped.end());
        assertEquals(2_000_000L, mapped.anchorDeltaNanos());
    }

    @Test void noSecondAnchorOrUnbracketedResultUsesExplicitSingleAnchor() {
        var a = anchor(1000, 10000);
        var b = anchor(2000, 11000);
        var mapped = GpuClockCalibration.map(a, b, 2500, 3000, 64, 1, 13000);
        assertEquals(11500L, mapped.begin());
        assertEquals(12000L, mapped.end());
        assertTrue(mapped.status().startsWith("single anchor"));
        var single = GpuClockCalibration.map(a, null, 1100, 1200, 64, 1, 13000);
        assertEquals(10100L, single.begin());
        assertEquals(10200L, single.end());
        assertNull(single.anchorDeltaNanos());
        assertNull(GpuClockCalibration.map(null, b, 1100, 1200, 64, 1, 13000).begin());
    }
}
