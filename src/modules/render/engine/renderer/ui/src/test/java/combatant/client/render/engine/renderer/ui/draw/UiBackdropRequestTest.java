/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiBackdropRequestTest {
    @Test
    void underlaySceneAndUiMixRequireIndependentBlurResults() {
        var scene = UiBackdropRequest.uiUnderlayGlass(null, UiBlurQuality.LIQUID_GLASS, 2.0f);
        var mixBlur = UiBackdropRequest.BlurParameters.of(UiBlurQuality.DEFAULT, 1.0f);
        assertTrue(scene.withUiUnderlay(UiBackdropRequest.UiUnderlayMode.BLUR,
                mixBlur, 0.5f).requiresIndependentUnderlayBlur());
        assertTrue(scene.withUiUnderlay(UiBackdropRequest.UiUnderlayMode.BLUR,
                scene.sceneBlur(), 0.5f).requiresIndependentUnderlayBlur());
        assertFalse(scene.requiresIndependentUnderlayBlur());
        assertFalse(scene.withUiUnderlay(UiBackdropRequest.UiUnderlayMode.PASS_THROUGH,
                mixBlur, 0.5f).requiresIndependentUnderlayBlur());
    }

    @Test
    void distinctSceneDomainsAndUnblurredSceneDoNotNeedAnExtraSnapshot() {
        var mixBlur = UiBackdropRequest.BlurParameters.defaults();
        for (var scene : new UiBackdropRequest[]{
                UiBackdropRequest.capturedSceneGlass(null, UiBlurQuality.DEFAULT, 1.0f),
                UiBackdropRequest.currentTargetGlass(null, UiBlurQuality.DEFAULT, 1.0f),
                UiBackdropRequest.stackedGlass(null, UiBlurQuality.DEFAULT, 1.0f)}) {
            assertFalse(scene.withUiUnderlay(UiBackdropRequest.UiUnderlayMode.BLUR,
                    mixBlur, 0.5f).requiresIndependentUnderlayBlur());
        }
        var unblurredScene = new UiBackdropRequest(UiBackdropRequest.SceneSource.UI_UNDERLAY,
                UiBackdropRequest.UiUnderlayMode.BLUR, UiBackdropRequest.BlurParameters.NONE,
                mixBlur, 1.0f, 0.5f, null);
        assertFalse(unblurredScene.requiresIndependentUnderlayBlur());
    }
}
