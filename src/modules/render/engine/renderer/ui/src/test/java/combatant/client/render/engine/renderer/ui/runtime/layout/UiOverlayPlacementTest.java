/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement.Alignment.*;
import static combatant.client.render.engine.renderer.ui.runtime.layout.UiOverlayPlacement.Side.*;
import static org.junit.jupiter.api.Assertions.*;

class UiOverlayPlacementTest {
    private static final UiBounds VIEWPORT = new UiBounds(10, 20, 200, 150);

    private static UiOverlayPlacement.Policy policy(UiOverlayPlacement.Side side, UiOverlayPlacement.Alignment alignment) {
        return new UiOverlayPlacement.Policy(side, alignment, 4, 5, true, false, 10, 10);
    }

    @Test void preferredSideAndPhysicalCrossAlignmentUseDocumentCoordinates() {
        var anchor = new UiBounds(50, 60, 40, 20);
        assertEquals(new UiBounds(50, 84, 60, 30), UiOverlayPlacement.place(anchor, VIEWPORT, 60, 30, policy(BOTTOM, START)).bounds());
        assertEquals(new UiBounds(40, 84, 60, 30), UiOverlayPlacement.place(anchor, VIEWPORT, 60, 30, policy(BOTTOM, CENTER)).bounds());
        assertEquals(new UiBounds(30, 84, 60, 30), UiOverlayPlacement.place(anchor, VIEWPORT, 60, 30, policy(BOTTOM, END)).bounds());
        assertEquals(new UiBounds(94, 55, 60, 30), UiOverlayPlacement.place(anchor, VIEWPORT, 60, 30, policy(RIGHT, CENTER)).bounds());
    }

    @Test void flipsWhenPreferredSideCannotFitAndClampsCrossAxis() {
        var p = UiOverlayPlacement.place(new UiBounds(190, 145, 15, 20), VIEWPORT, 80, 40, policy(BOTTOM, START));
        assertEquals(TOP, p.side());
        assertEquals(new UiBounds(125, 101, 80, 40), p.bounds());
        assertFalse(p.constrained());
        assertEquals(190, p.availableWidth());
        assertEquals(116, p.availableHeight());
    }

    @Test void constrainedPlacementChoosesMoreAreaAndRespectsMinimum() {
        var anchor = new UiBounds(80, 90, 30, 30);
        var p = UiOverlayPlacement.place(anchor, VIEWPORT, 300, 100, policy(BOTTOM, START));
        assertEquals(TOP, p.side());
        assertTrue(p.constrained());
        assertEquals(new UiBounds(15, 25, 190, 61), p.bounds());
        assertNull(UiOverlayPlacement.place(anchor, VIEWPORT, 100, 100,
                new UiOverlayPlacement.Policy(BOTTOM, START, 4, 5, true, false, 10, 70)));
    }

    @Test void disabledFlipAndAnchorWidthPreference() {
        var anchor = new UiBounds(70, 120, 80, 30);
        var p = UiOverlayPlacement.place(anchor, VIEWPORT, 20, 40,
                new UiOverlayPlacement.Policy(BOTTOM, START, 4, 5, false, true, 10, 10));
        assertEquals(BOTTOM, p.side());
        assertEquals(new UiBounds(70, 154, 80, 11), p.bounds());
        assertTrue(p.constrained());
    }

    @Test void pointAnchorCanFlipAtCornerAndOutsidePointIsRejected() {
        var p = UiOverlayPlacement.placePoint(205, 160, VIEWPORT, 50, 30, policy(BOTTOM, START));
        assertEquals(TOP, p.side());
        assertEquals(new UiBounds(155, 126, 50, 30), p.bounds());
        assertNull(UiOverlayPlacement.placePoint(211, 160, VIEWPORT, 50, 30, policy(BOTTOM, START)));
    }

    @Test void clipsPartialAnchorAndRejectsInvalidOrEmptyGeometry() {
        assertEquals(new UiBounds(10, 50, 10, 20), UiOverlayPlacement.intersection(new UiBounds(0, 50, 20, 20), VIEWPORT));
        assertNull(UiOverlayPlacement.place(new UiBounds(0, 0, 1, 1), VIEWPORT, 20, 20, policy(BOTTOM, START)));
        assertNull(UiOverlayPlacement.place(new UiBounds(50, 60, 10, 10), VIEWPORT, Float.NaN, 20, policy(BOTTOM, START)));
        assertNull(UiOverlayPlacement.place(new UiBounds(50, 60, 10, 10), UiBounds.ZERO, 20, 20, policy(BOTTOM, START)));
        assertThrows(IllegalArgumentException.class, () -> new UiOverlayPlacement.Policy(BOTTOM, START, -1, 0, false, false, 1, 1));
    }
}
