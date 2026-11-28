/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals.brewviewer;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class BrewTimingTest {
    @Test
    void waitsForCompleteInitialSync() {
        assertFalse(BrewTiming.ready(false, 15, 0, 400));
        for (int mask = 0; mask < 15; mask++) assertFalse(BrewTiming.ready(true, mask, 0, 400));
        assertTrue(BrewTiming.ready(true, 15, 0, 400));
        assertTrue(BrewTiming.ready(true, 15, 200, 800));
        assertFalse(BrewTiming.ready(true, 15, 801, 800));
        assertFalse(BrewTiming.ready(true, 15, -1, 800));
        assertFalse(BrewTiming.ready(true, 15, 0, -1));
        assertFalse(BrewTiming.ready(true, 15, 1, 0));
    }

    @Test
    void liveTimeDoesNotExtrapolateAuthoritativeValue() {
        assertEquals(120.0, BrewTiming.remaining(120, 20, true, 0.5f), 1e-9);
        assertEquals(120.0, BrewTiming.remaining(120, 200, true, 1f), 1e-9);
        assertEquals(0.0, BrewTiming.remaining(0, 0, true, 0f), 1e-9);
        assertEquals(0.0, BrewTiming.remaining(-1, 0, true, 0f), 1e-9);
    }

    @Test
    void cachedTimeIsBoundedAndSupportsFractionalTicks() {
        assertEquals(99.5, BrewTiming.remaining(120, 20, false, 0.5f), 1e-9);
        assertEquals(100.0, BrewTiming.remaining(120, 20, false, -1f), 1e-9);
        assertEquals(99.0, BrewTiming.remaining(120, 20, false, 2f), 1e-9);
        assertEquals(100.0, BrewTiming.remaining(120, 20, false, Float.NaN), 1e-9);
        assertEquals(0.0, BrewTiming.remaining(120, 120, false, 0.5f), 1e-9);
        assertEquals(0.0, BrewTiming.remaining(120, -1, false, 0f), 1e-9);
    }

    @Test
    void progressAndTimeUseServerDurationAndTickRate() {
        assertEquals(0.75, BrewTiming.progress(200, 800), 1e-9);
        assertEquals(0.5, BrewTiming.progress(400, 800), 1e-9);
        assertEquals(0.0, BrewTiming.progress(900, 800), 1e-9);
        assertEquals(1.0, BrewTiming.progress(0, 800), 1e-9);
        assertEquals(0.0, BrewTiming.progress(Double.NaN, 800), 1e-9);
        assertEquals(0.0, BrewTiming.progress(10, 0), 1e-9);
        assertEquals(10.0, BrewTiming.seconds(200, 20), 1e-9);
        assertEquals(5.0, BrewTiming.seconds(200, 40), 1e-9);
        assertEquals(0.0, BrewTiming.seconds(200, 0), 1e-9);
        assertEquals(0.0, BrewTiming.seconds(200, Double.NaN), 1e-9);
        assertEquals(0.0, BrewTiming.seconds(Double.POSITIVE_INFINITY, 20), 1e-9);
    }

    @Test
    void snapshotsAndOpenRequestsExpire() {
        assertTrue(BrewTiming.fresh(100, 100));
        assertTrue(BrewTiming.fresh(100, 700));
        assertFalse(BrewTiming.fresh(100, 701));
        assertFalse(BrewTiming.fresh(100, 99));
        assertTrue(BrewTiming.withinOpenWindow(100, 100));
        assertTrue(BrewTiming.withinOpenWindow(100, 1_500_000_100));
        assertFalse(BrewTiming.withinOpenWindow(100, 1_500_000_101));
        assertFalse(BrewTiming.withinOpenWindow(100, 99));
    }
}
