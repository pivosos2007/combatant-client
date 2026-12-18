/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.geometry.UiRect;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest.SceneSource.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiSpatialBackdropTest {
    private static UiCoverageProgram ramp(float from, float to) {
        return UiCoverageProgram.of(UiCoverageField.linear(0f, 0f, 100f, 0f, from, to,
                UiCoverageField.Curve.LINEAR));
    }

    @Test
    void sigmaAndFieldsRemainIndependentOfCompositeOpacity() {
        var radius = ramp(0f, .5f);
        var strength = ramp(1f, 0f);
        var spec = UiBlurSpec.ofRadius(20f).withFields(radius, strength).withOpacity(.4f).withBrightness(.8f);
        var plan = spec.spatialFilter();
        assertNotNull(plan);
        assertEquals(60f, plan.radiusPx());
        assertEquals(30f, plan.maximumRadius());
        assertEquals(60f, plan.resolve(800, 600, 400, 400).support().radiusX());
        assertEquals(45f, plan.resolve(800, 600, 400, 400).support().radiusY());
        assertSame(radius, plan.radiusProgram());
        assertSame(strength, plan.strengthProgram());
        assertEquals(1f, plan.strength());
        assertEquals(spec.fields(), spec.withRadius(10f).fields());
        var draw = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBlurComponent.backdropBlurRect(UiRect.of(10, 10, 50, 20), 8f,
                        CURRENT_TARGET, spec, .5f, null));
        assertEquals(.2f, draw.alpha());
        assertEquals(.8f, draw.brightness());
        assertEquals(plan, draw.spatial());
    }

    @Test
    void uniformOrInactiveFieldsDoNotAccidentallyCapture() {
        var bounds = UiRect.of(0, 0, 80, 20);
        var spec = UiBlurSpec.ofRadius(8f);
        assertNull(spec.spatialFilter());
        assertNull(assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                UiBlurComponent.backdropBlurRect(bounds, 4f, spec)).spatial());
        assertNull(UiBlurComponent.backdropBlurRect(bounds, 4f,
                spec.withFields(ramp(0, 0), UiCoverageProgram.FULL)));
        assertNull(UiBlurComponent.backdropBlurRect(bounds, 4f,
                spec.withFields(UiCoverageProgram.FULL, ramp(0, 0))));
        assertNull(UiBlurComponent.backdropBlurRect(bounds, 4f,
                spec.withFields(UiCoverageProgram.FULL, ramp(0, 1)).withOpacity(0f)));
        assertThrows(IllegalArgumentException.class, () -> UiBlurSpec.ofRadius(Float.MAX_VALUE)
                .withFields(UiCoverageProgram.FULL, UiCoverageProgram.FULL));
    }

    @Test
    void requestKeySeparatesSceneSourceAndSpatialFields() {
        var bounds = UiRect.of(0, 0, 100, 50);
        var spec = UiBlurSpec.ofRadius(24f).withFields(ramp(0, 1), UiCoverageProgram.FULL);
        var current = UiBackdropRequest.spatialBlur(CURRENT_TARGET, bounds, spec.spatialFilter());
        var scene = UiBackdropRequest.spatialBlur(CAPTURED_SCENE, bounds, spec.spatialFilter());
        assertTrue(current.requiresOrderedTargetRead());
        assertFalse(scene.requiresOrderedTargetRead());
        assertTrue(scene.requiresCapturedScene());
        assertFalse(scene.sceneBlur().enabled());
        assertFalse(current.compatibleInputs(scene));
        assertTrue(scene.compatibleInputs(scene.withCaptureBounds(UiRect.of(20, 20, 50, 20))));
        assertFalse(scene.compatibleInputs(UiBackdropRequest.spatialBlur(CAPTURED_SCENE, bounds,
                spec.withFields(ramp(1, 0), UiCoverageProgram.FULL).spatialFilter())));
        assertFalse(scene.compatibleInputs(UiBackdropRequest.capturedSceneBlur(bounds, UiBlurQuality.DEFAULT, 1f)));
        assertThrows(IllegalArgumentException.class, () -> UiBackdropRequest.spatialBlur(
                UI_UNDERLAY, bounds, spec.spatialFilter()));
        assertThrows(IllegalArgumentException.class, () -> scene.withUiUnderlay(
                UiBackdropRequest.UiUnderlayMode.PASS_THROUGH, null, .5f));
    }
}
