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

final class RhiTextureCopyPlanTest {
    @Test void regionBoundsUseExtentsWithoutIntegerOverflow() {
        var region = new RhiTextureCopyPlan.Region(6, 12, 8, 4);
        assertTrue(region.fits(14, 16));
        assertFalse(region.fits(13, 16));
        assertFalse(region.fits(14, 15));
        assertFalse(new RhiTextureCopyPlan.Region(Integer.MAX_VALUE, 0, 2, 1)
                .fits(Integer.MAX_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> new RhiTextureCopyPlan.Region(-1, 0, 1, 1));
    }

    @Test void preparedNpotLevelsUseExplicitOffsetsAndDestinationExtents() {
        var regions = new ArrayList<>(List.of(
                new RhiTextureCopyPlan.Region(13, 7, 7, 3),
                new RhiTextureCopyPlan.Region(6, 2, 3, 1),
                new RhiTextureCopyPlan.Region(5, 1, 1, 1)));
        var plan = new RhiTextureCopyPlan(regions);
        regions.clear();
        assertEquals(7, plan.width());
        assertEquals(3, plan.height());
        assertEquals(3, plan.mipLevels());
        assertEquals(5, plan.levels().get(2).x());
        assertThrows(UnsupportedOperationException.class, () -> plan.levels().clear());
    }

    @Test void malformedPyramidsAndExcessLevelsAreRejected() {
        var region = new RhiTextureCopyPlan.Region(0, 0, 4, 4);
        assertThrows(IllegalArgumentException.class, () -> new RhiTextureCopyPlan(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new RhiTextureCopyPlan(List.of(region, region)));
        var one = new RhiTextureCopyPlan.Region(0, 0, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> new RhiTextureCopyPlan(List.of(one, one)));
        assertEquals(1, RhiTextureCopyPlan.baseOnly(region).mipLevels());
    }
}
