/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandStats;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static combatant.client.render.engine.renderer.ui.UiEffectTargets.Attachment.*;
import static combatant.client.render.engine.renderer.ui.UiEffectTargets.Domain.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiTransientTargetPlanTest {
    @Test
    void alternatingFragmentsReuseExactListsAndDescriptors() {
        var plan = new UiTransientTargetPlan();
        plan.begin(1920, 1080);
        plan.requireBlur(CAPTURED_WORLD, 2);
        plan.requireBlur(CAPTURED_WORLD, 2);
        plan.require(EFFECTS);
        var first = plan.finish();
        assertEquals(3, first.size());
        plan.begin(1920, 1080);
        plan.requireBlur(CAPTURED_WORLD, 3);
        var second = plan.finish();
        assertSame(first.getFirst(), second.getFirst());
        plan.begin(1920, 1080);
        plan.requireBlur(CAPTURED_WORLD, 2);
        plan.require(EFFECTS);
        assertSame(first, plan.finish());
        assertEquals(3, plan.requests());
        assertEquals(1, plan.hits());
        assertEquals(4, plan.descriptorsCreated());
    }

    @Test
    void firstUseOrderAndDomainArePartOfFragmentIdentity() {
        var plan = new UiTransientTargetPlan();
        plan.begin(100, 50);
        plan.requireBlur(CAPTURED_WORLD, 1);
        plan.requireBlur(SURFACE, 1);
        var first = plan.finish();
        plan.begin(100, 50);
        plan.requireBlur(SURFACE, 1);
        plan.requireBlur(CAPTURED_WORLD, 1);
        var second = plan.finish();
        assertEquals(List.of(first.getLast(), first.getFirst()), second);
        assertNotSame(first, second);
        assertEquals(2, plan.descriptorsCreated());
        assertEquals(0, plan.hits());
        assertEquals("ui-blur-surface-level-0", second.getFirst().logicalName());
    }

    @Test
    void resizeInvalidatesCacheWithoutMutatingPriorPlan() {
        var plan = new UiTransientTargetPlan();
        plan.begin(1920, 1080);
        plan.requireBlur(CURRENT_TARGET, 5);
        plan.require(CURRENT_TARGET_SNAPSHOT);
        var old = plan.finish();
        plan.resetMetrics();
        plan.begin(1, 1);
        plan.requireBlur(CURRENT_TARGET, 5);
        plan.require(CURRENT_TARGET_SNAPSHOT);
        var resized = plan.finish();
        assertEquals(960, old.getFirst().width());
        assertTrue(resized.stream().allMatch(d -> d.width() == 1 && d.height() == 1));
        assertEquals(6, plan.descriptorsCreated());
        assertEquals(0, plan.hits());
        assertThrows(UnsupportedOperationException.class, () -> old.clear());
        plan.begin(1, 1);
        assertTrue(plan.finish().isEmpty());
        assertEquals(1, plan.requests());
    }

    @Test
    void countersAreFrameScoped() {
        var stats = new UiCommandStats();
        stats.beginFrame(1);
        stats.addTransientPlanningStats(2, 1, 4);
        var snapshot = stats.snapshot();
        stats.beginFrame(1);
        assertEquals(2, stats.snapshot().transientPlanRequests());
        stats.beginFrame(2);
        assertEquals(0, stats.snapshot().transientPlanRequests());
        assertEquals(1, snapshot.transientPlanHits());
        assertEquals(4, snapshot.transientDescriptorsCreated());
    }
    @Test
    void declarationsUseExistingRuntimePoolKeys() {
        var plan = new UiTransientTargetPlan();
        plan.begin(1919, 1079);
        for (var attachment : UiEffectTargets.Attachment.values()) plan.require(attachment);
        var targets = plan.finish();
        assertEquals(8, targets.size());
        assertEquals("UI.materialOutput|combatant-ui-material-output", targets.get(0).logicalKey());
        assertEquals("UI.effects|combatant-ui-effects", targets.get(1).logicalKey());
        assertEquals("UI.glassSource|combatant-ui-glass-source", targets.get(2).logicalKey());
        assertEquals("UI.currentTargetSnapshot|combatant-ui-current-target-snapshot", targets.get(3).logicalKey());
        assertEquals("UI.uiUnderlay|combatant-ui-underlay", targets.get(4).logicalKey());
        assertEquals("UI.glassOverlay|combatant-ui-glass-overlay", targets.get(5).logicalKey());
        assertEquals("UI.auxiliaryTargetSnapshot|combatant-ui-auxiliary-target-snapshot", targets.get(6).logicalKey());
        assertEquals("UI.compositeSource|combatant-ui-composite-source", targets.get(7).logicalKey());
        for (var target : targets) {
            assertEquals(1919, target.width());
            assertEquals(1079, target.height());
            assertEquals(TransientTargetDescriptor.Lifetime.FRAME, target.lifetime());
        }
    }

}
