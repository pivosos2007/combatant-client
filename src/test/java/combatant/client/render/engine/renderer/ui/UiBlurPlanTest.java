/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiBlurPlanTest {
    @Test
    void capturedBackdropAndOrderedCoverBlurHaveDistinctInputs() {
        UiRect bounds = new UiRect(10, 20, 100, 40);
        var backdrop = UiBackdropRequest.capturedSceneBlur(bounds, UiBlurQuality.MEDIUM, 1f);
        var cover = UiBackdropRequest.currentTargetBlur(bounds, UiBlurQuality.MEDIUM, 1f);

        assertTrue(backdrop.requiresCapturedScene());
        assertFalse(backdrop.requiresOrderedTargetRead());
        assertFalse(backdrop.requiresUiUnderlayCapture());
        assertFalse(cover.requiresCapturedScene());
        assertTrue(cover.requiresOrderedTargetRead());
        assertFalse(cover.requiresUiUnderlayCapture());
        assertFalse(cover.uiBlur().enabled());
        assertEquals(backdrop.sceneBlur(), cover.sceneBlur());
        assertFalse(backdrop.compatibleInputs(cover));
        assertEquals(bounds, cover.captureBounds());

        var stacked = UiBackdropRequest.stackedGlass(bounds, UiBlurQuality.MEDIUM, 1f);
        assertTrue(stacked.requiresOrderedTargetRead());
        assertTrue(stacked.requiresCapturedScene());
    }

    @Test
    void combinesNearbyConsumersWithoutMixingProfilesOrGenerations() {
        UiBlurPlan plan = new UiBlurPlan();
        UiRect first = new UiRect(10, 10, 80, 30);
        UiRect second = new UiRect(10, 45, 80, 30);
        plan.add(2, 1.5f, first);
        plan.add(2, 1.5f, second);
        assertEquals(new UiRect(10, 10, 80, 65), plan.bounds(2, 1.5f, first));
        assertEquals(first, plan.bounds(3, 1.5f, first));
        assertEquals(first, plan.bounds(2, 2, first));
        assertNull(plan.bounds(2, 1.5f, null));
        plan.clear();
        assertEquals(first, plan.bounds(2, 1.5f, first));
    }

    @Test
    void distantPanelsDoNotForceFullscreenWork() {
        UiBlurPlan plan = new UiBlurPlan();
        UiRect first = new UiRect(0, 0, 30, 30);
        plan.add(2, 1, first);
        plan.add(2, 1, new UiRect(1900, 1000, 30, 30));
        assertEquals(first, plan.bounds(2, 1, first));
    }

    @Test
    void distantIslandDoesNotDisableNearbyCluster() {
        UiBlurPlan plan = new UiBlurPlan();
        UiRect first = new UiRect(10, 10, 80, 30);
        UiRect second = new UiRect(10, 45, 80, 30);
        UiRect distant = new UiRect(1900, 1000, 30, 30);
        plan.add(2, 1f, first);
        plan.add(2, 1f, distant);
        plan.add(2, 1f, second);
        UiRect shared = plan.bounds(2, 1f, first);
        assertEquals(new UiRect(10, 10, 80, 65), shared);
        assertSame(shared, plan.bounds(2, 1f, second));
        assertSame(distant, plan.bounds(2, 1f, distant));
    }

    @Test
    void duplicateDemandCannotBuyDistantCoverage() {
        UiBlurPlan plan = new UiBlurPlan();
        UiRect first = new UiRect(0, 0, 20, 20);
        for (int i = 0; i < 1000; i++) plan.add(2, 1f, first);
        UiRect distant = new UiRect(500, 0, 20, 20);
        plan.add(2, 1f, distant);
        assertSame(first, plan.bounds(2, 1f, first));
        assertSame(distant, plan.bounds(2, 1f, distant));
    }

    @Test
    void boundedOverflowAndInvalidDemandRetainActualConsumerBounds() {
        UiBlurPlan plan = new UiBlurPlan();
        for (int i = 0; i < UiBlurPlan.MAX_CLUSTERS; i++) {
            plan.add(2, 1f, new UiRect(i * 1000, 0, 20, 20));
        }
        UiRect extra = new UiRect(100000, 0, 20, 20);
        plan.add(2, 1f, extra);
        assertSame(extra, plan.bounds(2, 1f, extra));
        UiRect invalid = new UiRect(Float.NaN, 0, 20, 20);
        plan.add(2, 1f, invalid);
        assertSame(invalid, plan.bounds(2, 1f, invalid));
        plan.clear();
        UiRect next = new UiRect(0, 100, 20, 20);
        plan.add(2, 1f, next);
        assertSame(next, plan.bounds(2, 1f, next));
    }

    @Test
    void regionalRecomputePreservesEarlierCoverageWithinItsCostBudget() {
        UiBlurRegion first = new UiBlurRegion(10, 10, 100, 50);
        UiBlurRegion second = new UiBlurRegion(10, 55, 100, 50);
        UiBlurRegion union = second.mergeNearby(first);
        assertTrue(union.contains(first));
        assertTrue(union.contains(second));
        assertEquals(first, first.mergeNearby(new UiBlurRegion(1900, 1000, 30, 30)));
    }
}
