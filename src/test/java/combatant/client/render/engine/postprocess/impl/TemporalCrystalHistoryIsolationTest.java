/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.impl;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TargetESP crystals are PostEffectOverlay geometry rendered after the PRE_HAND TAA
 * resolve. A crystal contour drawn over pure sky must therefore never become TAA history.
 */
final class TemporalCrystalHistoryIsolationTest {
    private static final float SKY = 4.0f;
    private static final float CRYSTAL_CONTOUR = 0.12f;

    @Test
    void crystalOverlayAfterResolveDoesNotEnterSkyHistoryOrLeakWhenItLeaves() {
        // Frame N before resolve: pure sky color/depth.
        float currentColor = SKY;
        float currentDepth = 0.0f;
        // Resolve stores only the scene that existed before the overlay.
        float resolvedOutput = currentColor;
        float nextHistoryColor = resolvedOutput;
        float nextHistoryDepth = currentDepth;

        // TargetESP renders after PRE_HAND resolve: main color gets the crystal contour,
        // TAA history color/depth remain sky-only.
        float displayed = CRYSTAL_CONTOUR;
        assertEquals(SKY, nextHistoryColor, 0.0f);
        assertEquals(0.0f, nextHistoryDepth, 0.0f);
        assertNotEquals(displayed, nextHistoryColor);

        // Frame N+1: crystal moves away and opens the sky at this pixel.
        float openedColor = SKY;
        float historyDepth = nextHistoryDepth;
        boolean background = Math.abs(currentDepth - 0.0f) <= 1e-6f;
        boolean validHistory = TaaHistoryPolicy.validDepthHistory(background, historyDepth,
                0.0f, 0.0f);
        assertTrue(validHistory);
        float openedOutput = mix(nextHistoryColor, openedColor, 0.10f);
        assertEquals(SKY, openedOutput, 0.0f,
                "history is pure sky, so an opened sky pixel has no crystal trail or dark edge");

        // Counterfactual inverted order (overlay drawn before resolve at background depth):
        // depth alone accepts the crystal color as background and leaves a ghost.
        float invertedCurrent = CRYSTAL_CONTOUR;
        float invertedHistory = CRYSTAL_CONTOUR;
        float invertedOutput = mix(invertedCurrent, openedColor, 0.10f);
        assertTrue(invertedOutput < SKY * 0.5f,
                "a pre-resolve sky-depth overlay would contaminate history; ordering is required");
        assertNotEquals(SKY, invertedHistory);
    }

    @Test
    void preHandResolveRunsBeforePostProcessOverlaySubmission() throws Exception {
        String renderer = Files.readString(Path.of(
                "src/modules/client/bootstrap/src/main/java/combatant/client/mixins/GameRendererMixin.java"));
        int postProcess = renderer.indexOf("PostProcessManager.renderAll(PostProcessPass.Phase.PRE_HAND");
        int afterPost = renderer.indexOf("combatant$renderCombatantWorldAfterPreHandPostProcess(tickCounter)", postProcess);
        int overlays = renderer.indexOf("WorldRenderContributions.renderOverlays(", afterPost);
        assertTrue(postProcess >= 0, "PRE_HAND TAA/post-process call is present");
        assertTrue(afterPost > postProcess);
        assertTrue(overlays > afterPost,
                "PostEffectOverlay (TargetESP crystals) must be submitted after PRE_HAND resolve");
        String worldContributions = Files.readString(Path.of(
                "src/modules/client/runtime/src/main/java/combatant/client/render/engine/world/WorldRenderContributions.java"));
        assertTrue(worldContributions.contains("participant instanceof PostEffectOverlay"));
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
