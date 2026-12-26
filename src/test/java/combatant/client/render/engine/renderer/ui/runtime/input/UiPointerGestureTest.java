/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.renderer.ui.runtime.input.UiPointerGesture.Transition.*;
import static org.junit.jupiter.api.Assertions.*;

class UiPointerGestureTest {
    private static final UiPointerGesture.Policy POLICY = new UiPointerGesture.Policy(4, 500, true, true);

    @Test void tapRequiresOriginalHitAndNeverFiresTwice() {
        var g = new UiPointerGesture(POLICY, 10, 10, 100);
        assertEquals(NONE, g.advance(12, 12, 200, false));
        assertEquals(TAP, g.finish(true));
        assertEquals(NONE, g.finish(true));
        assertEquals(CANCEL, new UiPointerGesture(POLICY, 10, 10, 100).finish(false));
    }

    @Test void thresholdWinsAtHoldDeadlineAndDragRetainsReleaseOutside() {
        var g = new UiPointerGesture(POLICY, 0, 0, 100);
        assertEquals(NONE, g.advance(4, 0, 599, false));
        assertEquals(DRAG_BEGIN, g.advance(4, 1, 600, false));
        assertEquals(NONE, g.advance(4, 1, 700, false));
        assertEquals(DRAG_UPDATE, g.advance(4, 1, 701, true));
        assertEquals(DRAG_UPDATE, g.advance(200, 1, 702, false));
        assertEquals(DRAG_END, g.finish(false));
    }

    @Test void stationaryHoldIsExclusiveAndOneShot() {
        var g = new UiPointerGesture(POLICY, 0, 0, 100);
        assertEquals(NONE, g.advance(0, 0, 599, false));
        assertEquals(HOLD, g.advance(0, 0, 600, false));
        assertEquals(NONE, g.advance(80, 80, 700, false));
        assertEquals(NONE, g.finish(true));
    }

    @Test void movementWithoutDragSuppressesTapAndHoldEvenAfterReturning() {
        var g = new UiPointerGesture(new UiPointerGesture.Policy(4, 500, true, false), 0, 0, 100);
        assertEquals(NONE, g.advance(5, 0, 200, false));
        assertEquals(NONE, g.advance(0, 0, 800, false));
        assertEquals(CANCEL, g.finish(true));
    }

    @Test void repeatedHoldEmitsOnlyWhilePressedAndStopsOnRelease() {
        var g = new UiPointerGesture(new UiPointerGesture.Policy(4, 100, true, true, false, 50), 0, 0, 100);
        assertEquals(NONE, g.advance(0, 0, 199, false));
        assertEquals(HOLD, g.advance(0, 0, 200, false));
        assertEquals(NONE, g.advance(0, 0, 249, false));
        assertEquals(HOLD_REPEAT, g.advance(0, 0, 250, false));
        assertEquals(NONE, g.advance(0, 0, 299, false));
        assertEquals(HOLD_REPEAT, g.advance(40, 40, 300, false));
        assertEquals(NONE, g.finish(true));
        assertEquals(NONE, g.advance(0, 0, 1000, false));
        var noRepeat = new UiPointerGesture(new UiPointerGesture.Policy(4, 100, false, false), 0, 0, 0);
        assertEquals(HOLD, noRepeat.advance(0, 0, 100, false));
        assertEquals(NONE, noRepeat.advance(0, 0, 1000, false));
        assertThrows(IllegalArgumentException.class,
                () -> new UiPointerGesture.Policy(4, 0, true, true, false, 50));
    }

    @Test void invalidGeometryAndTimeCancelWithoutTerminalAction() {
        var g = new UiPointerGesture(POLICY, 0, 0, 100);
        assertEquals(CANCEL, g.advance(Float.NaN, 0, 200, false));
        assertEquals(NONE, g.finish(true));
        assertEquals(CANCEL, new UiPointerGesture(POLICY, 0, 0, 100).advance(0, 0, 99, false));
        assertThrows(IllegalArgumentException.class, () -> new UiPointerGesture.Policy(-1, 0, true, false));
        assertThrows(IllegalArgumentException.class, () -> new UiPointerGesture.Policy(1, 0, false, false));
    }
}
