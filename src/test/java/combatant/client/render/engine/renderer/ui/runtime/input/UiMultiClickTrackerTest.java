/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiMultiClickTrackerTest {
    @Test void exactIdentityAndSlopPermitDoubleAndTripleOnlyOnce() {
        var clicks = new UiMultiClickTracker();
        Object draft = new Object();
        assertEquals(1, clicks.begin(draft, 10, 0));
        clicks.complete(draft, 10, 100, 1);
        assertEquals(2, clicks.begin(draft, 14, 200));
        assertEquals(1, clicks.begin(draft, 14, 201));
        clicks.complete(draft, 14, 300, 2);
        assertEquals(3, clicks.begin(draft, 10, 400));
        clicks.complete(draft, 10, 500, 3);
        assertEquals(1, clicks.begin(draft, 10, 600));
    }

    @Test void staleIdentityDistanceTimeAndCancellationBreakSequence() {
        var clicks = new UiMultiClickTracker();
        Object draft = new Object();
        clicks.complete(draft, 10, 100, 1);
        assertEquals(1, clicks.begin(new Object(), 10, 200));
        clicks.complete(draft, 10, 300, 1);
        assertEquals(1, clicks.begin(draft, 15, 400));
        clicks.complete(draft, 10, 500, 1);
        clicks.expire(500 + UiMultiClickTracker.WINDOW_NANOS + 1);
        assertEquals(1, clicks.begin(draft, 10, 600));
        clicks.complete(draft, 10, 700, 1);
        clicks.reset();
        assertEquals(1, clicks.begin(draft, 10, 800));
        assertFalse(UiMultiClickTracker.withinSlop(0, Float.NaN));
    }
}
