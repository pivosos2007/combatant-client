/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.postprocess.impl;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class MaskBlurPlanTest {
    @Test
    void directFullPassesRetainExtentAndRadii() {
        MaskBlurPlan plan = MaskBlurPlan.create(801, 601, 6.0f, false);
        assertEquals(801, plan.width());
        assertEquals(601, plan.height());
        assertFalse(plan.outline());
        assertEquals(List.of(
                new MaskBlurPlan.Pass(MaskBlurPlan.Stage.GLOW_FROM_MASK, 6.0f),
                new MaskBlurPlan.Pass(MaskBlurPlan.Stage.GLOW_VERTICAL, 6.0f)), plan.passes());

        MaskBlurPlan clamped = MaskBlurPlan.create(801, 601, Float.NaN, false);
        assertEquals(0.0f, clamped.passes().getFirst().radius());
        assertEquals(801, clamped.width());
    }

    @Test
    void wideRadiusSelectsHalfAndQuarterCeilReducedTargetsWithScaledRadius() {
        MaskBlurPlan half = MaskBlurPlan.create(801, 601, 7.0f, false);
        assertEquals(401, half.width());
        assertEquals(301, half.height());
        assertEquals(List.of(MaskBlurPlan.Stage.DOWNSAMPLE, MaskBlurPlan.Stage.GLOW_HORIZONTAL,
                MaskBlurPlan.Stage.GLOW_VERTICAL), half.passes().stream().map(MaskBlurPlan.Pass::stage).toList());
        assertEquals(7.0f * 401f / 801f, half.passes().get(1).radius(), 1e-5f);
        assertEquals(7.0f * 301f / 601f, half.passes().get(2).radius(), 1e-5f);
        assertEquals(0.0f, half.passes().getFirst().radius());

        MaskBlurPlan quarter = MaskBlurPlan.create(801, 601, 25.0f, false);
        assertEquals(201, quarter.width());
        assertEquals(151, quarter.height());
        assertEquals(25.0f * 201f / 801f, quarter.passes().get(1).radius(), 1e-5f);
        assertEquals(25.0f * 151f / 601f, quarter.passes().get(2).radius(), 1e-5f);
    }

    @Test
    void outlineUsesFullExtentAndClampsRadius() {
        MaskBlurPlan outline = MaskBlurPlan.create(320, 200, 99.0f, true);
        assertEquals(320, outline.width());
        assertEquals(200, outline.height());
        assertEquals(List.of(
                new MaskBlurPlan.Pass(MaskBlurPlan.Stage.OUTLINE_HORIZONTAL, 63.0f),
                new MaskBlurPlan.Pass(MaskBlurPlan.Stage.OUTLINE_VERTICAL, 63.0f)), outline.passes());
    }
}
