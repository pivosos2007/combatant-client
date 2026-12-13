/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class UiContourTopologyTest {
    @Test void segmentIntersectionIncludesTouchesAndCollinearOverlap() {
        assertTrue(UiContourTopology.intersects(0, 0, 10, 10, 0, 10, 10, 0));
        assertTrue(UiContourTopology.intersects(0, 0, 10, 0, 5, 0, 20, 0));
        assertTrue(UiContourTopology.intersects(0, 0, 10, 0, 10, 0, 10, 10));
        assertFalse(UiContourTopology.intersects(0, 0, 10, 0, 11, 0, 20, 0));
        assertFalse(UiContourTopology.intersects(0, 0, 10, 0, 0, 1, 10, 1));
    }

    @Test void incidentEdgesPermitStraightContinuationButNotOverlappingRays() {
        assertTrue(UiContourTopology.incidentEdgesOverlap(0, 0, 10, 0, 5, 0));
        assertFalse(UiContourTopology.incidentEdgesOverlap(0, 0, 10, 0, -5, 0));
        assertFalse(UiContourTopology.incidentEdgesOverlap(0, 0, 10, 0, 0, 5));
    }
}
