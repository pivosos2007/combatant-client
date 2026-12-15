/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandStats;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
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
    void textReplayDeclaresSnapshotOnlyForPotentiallyAliasedSources() {
        var plan = new UiTransientTargetPlan();
        for (var source : UiBackdropRequest.SceneSource.values()) {
            for (boolean blur : new boolean[]{false, true}) {
                plan.begin(128, 64);
                var request = new UiBackdropRequest(source, UiBackdropRequest.UiUnderlayMode.NONE,
                        blur ? UiBackdropRequest.BlurParameters.of(UiBlurQuality.MEDIUM, 1f)
                                : UiBackdropRequest.BlurParameters.NONE,
                        UiBackdropRequest.BlurParameters.NONE, 1f, 0f, null);
                plan.requireTextReplaySnapshot(request);
                plan.requireTextReplaySnapshot(request);
                var targets = plan.finish();
                boolean possibleAlias = request.requiresCapturedScene() || request.usesUiUnderlayAsScene();
                assertEquals(possibleAlias ? 1 + (blur ? UiBlurQuality.MEDIUM.iterations : 0) : 0, targets.size());
                if (possibleAlias) {
                    assertEquals("UI.currentTargetSnapshot|combatant-ui-current-target-snapshot", targets.getFirst().logicalKey());
                    for (int i = 1; i < targets.size(); i++) {
                        assertEquals("UiPassCompiler.blur|ui-blur-current-target-level-" + (i - 1), targets.get(i).logicalKey());
                    }
                }
            }
        }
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
        assertEquals(6, targets.size());
        assertEquals("UI.materialOutput|combatant-ui-material-output", targets.get(0).logicalKey());
        assertEquals("UI.effects|combatant-ui-effects", targets.get(1).logicalKey());
        assertEquals("UI.glassSource|combatant-ui-glass-source", targets.get(2).logicalKey());
        assertEquals("UI.currentTargetSnapshot|combatant-ui-current-target-snapshot", targets.get(3).logicalKey());
        assertEquals("UI.uiUnderlay|combatant-ui-underlay", targets.get(4).logicalKey());
        assertEquals("UI.glassOverlay|combatant-ui-glass-overlay", targets.get(5).logicalKey());
        for (var target : targets) {
            assertEquals(1919, target.width());
            assertEquals(1079, target.height());
            assertEquals(TransientTargetDescriptor.Lifetime.FRAME, target.lifetime());
        }
    }

    @Test
    void textGlassDeclaresItsActualSceneQualityAndDomain() {
        var plan = new UiTransientTargetPlan();
        for (var source : UiBackdropRequest.SceneSource.values()) {
            for (var quality : UiBlurQuality.values()) {
                plan.begin(1919, 1079);
                var request = new UiBackdropRequest(source, UiBackdropRequest.UiUnderlayMode.NONE,
                        UiBackdropRequest.BlurParameters.of(quality, 1f),
                        UiBackdropRequest.BlurParameters.NONE, 1f, 0f, null);
                plan.requireTextSceneBlur(request);
                var targets = plan.finish();
                String domain = switch (source) {
                    case CAPTURED_SCENE, STACKED_LENSES -> "captured-world";
                    case CURRENT_TARGET -> "current-target";
                    case UI_UNDERLAY -> "ui-underlay";
                    case NONE -> null;
                };
                boolean fine = quality == UiBlurQuality.FINE;
                assertEquals(domain == null ? 0 : fine ? 2 : quality.iterations, targets.size());
                for (int i = 0; i < targets.size(); i++) {
                    var target = targets.get(i);
                    String suffix = fine ? (i == 0 ? "-fine-horizontal" : "-fine-vertical") : "-level-" + i;
                    assertEquals("UiPassCompiler.blur|ui-blur-" + domain + suffix, target.logicalKey());
                    assertEquals(fine ? 1919 : Math.max(1, 1919 >> (i + 1)), target.width());
                    assertEquals(fine ? 1079 : Math.max(1, 1079 >> (i + 1)), target.height());
                }
            }
        }
        plan.begin(1919, 1079);
        var sharp = new UiBackdropRequest(UiBackdropRequest.SceneSource.CURRENT_TARGET,
                UiBackdropRequest.UiUnderlayMode.BLUR, UiBackdropRequest.BlurParameters.NONE,
                UiBackdropRequest.BlurParameters.defaults(), 1f, 1f, null);
        plan.requireTextSceneBlur(sharp);
        assertTrue(plan.finish().isEmpty());
    }
}
