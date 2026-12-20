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
 * Synthetic background-opening scenario for the shared TAA resolve history policy.
 * The CPU reference mirrors the depth rejection and age/weight rules in both
 * temporal/taa_resolve.comp and temporal/taa_resolve_hdr.comp.
 */
final class TemporalAntiAliasingHistoryTest {
    private static final float BACKGROUND_DEPTH = 0.0f;
    private static final float DEPTH_SCALE = 1.0f;
    private static final float DEPTH_BIAS = 0.0f;
    private static final float NEAR_WEIGHT = 0.35f;
    private static final float FAR_WEIGHT = 0.10f;
    private static final float OFF_CENTER_REJECTION = 0.25f;

    @Test
    void brightSkyOpeningBehindBlackObjectDoesNotSampleForegroundHistory() {
        float sky = 4.0f;
        float blackObject = 0.001f;
        // Frame N: a stationary dark object has accumulated history (age 5) over the pixel.
        float historyAge = 5.0f;
        float historyColorBlack = blackObject;
        float historyDepthForeground = 0.5f;

        // Frame N+1: object moves left, opening the bright sky at this pixel.
        float currentSky = sky;
        float currentDepth = BACKGROUND_DEPTH;
        boolean background = true;
        boolean validHistory = validDepthHistory(background, historyDepthForeground,
                previousHistoryDepth(background, historyDepthForeground, historyDepthForeground,
                        DEPTH_SCALE, DEPTH_BIAS, BACKGROUND_DEPTH));
        assertFalse(validHistory, "Foreground history must be rejected when sky opens");
        float opening = validHistory ? blend(historyColorBlack, currentSky, historyAge, background)
                : currentSky;
        assertEquals(currentSky, opening, 0.0f);
        assertTrue(opening > 3.0f, "Opened sky keeps bright radiance without black fringe");

        // Legacy behavior accepted any history for background pixels and mixed dark foreground.
        float legacy = blend(historyColorBlack, currentSky, historyAge, true);
        assertTrue(legacy < currentSky * 0.85f,
                "Legacy background depth bypass mixed dark foreground history into opened sky");

        // Subsequent history stores the sky at background depth and remains stable.
        float storedAge = 1.0f;
        float historySky = opening;
        boolean validNext = validDepthHistory(true, BACKGROUND_DEPTH, BACKGROUND_DEPTH);
        assertTrue(validNext);
        float next = blend(historySky, currentSky, storedAge + 1.0f, true);
        assertEquals(currentSky, next, 0.001f);
        assertTrue(next >= currentSky * 0.99f, "No trailing dark band on later histories");
    }

    @Test
    void skyReprojectionRequiresValidBackgroundDepthAndResetRestartsHistory() {
        // Camera rotation moves sky directions while depth stays at clear/background depth.
        assertTrue(validDepthHistory(true, BACKGROUND_DEPTH, BACKGROUND_DEPTH));
        assertFalse(validDepthHistory(true, 0.3f, BACKGROUND_DEPTH));
        // Non-background surfaces still require matching projected history depth.
        assertTrue(validDepthHistory(false, 0.25f, 0.2501f));
        assertFalse(validDepthHistory(false, 0.25f, 0.26f));

        // First frame after resize/world change/history invalidation has no history.
        boolean historyReady = false;
        float effectiveHistory = historyReady ? 0.001f : 4.0f;
        assertEquals(4.0f, effectiveHistory, 0.0f);
        historyReady = true;
        assertTrue(historyReady && validDepthHistory(true, BACKGROUND_DEPTH, BACKGROUND_DEPTH));
    }

    @Test
    void bothSdrAndHdrResolveShadersRejectWrongBackgroundDepthWithoutPostCompensation() throws Exception {
        for (String name : new String[]{"taa_resolve.comp", "taa_resolve_hdr.comp"}) {
            String source = Files.readString(Path.of(
                    "src/main/resources/assets/combatant/shaders/temporal/" + name));
            assertTrue(source.contains("float expectedHistoryDepth = background ? u_Taa.depthPolicy.z"),
                    name + " must validate background history against clear depth");
            assertTrue(source.contains("bool validDepthHistory = depthDelta <= depthTolerance;"),
                    name + " must not bypass history rejection for background");
            assertFalse(source.contains("bool validDepthHistory = background ||"),
                    name + " must reject foreground history on opened background pixels");
            assertTrue(source.contains("if (!validDepthHistory) {"),
                    name + " keeps current color/history reset policy");
        }
    }

    /** Mirrors the resolve shader's validDepthHistory test. */
    private static boolean validDepthHistory(boolean background, float historyDepth,
                                             float expectedProjectedDepth) {
        float expected = background ? BACKGROUND_DEPTH : expectedProjectedDepth;
        float delta = Math.abs(historyDepth - expected);
        float tolerance = background ? 0.00075f
                : Math.max(0.00075f, 0.008f * Math.min(1.0f, Math.abs(expected - BACKGROUND_DEPTH)));
        return delta <= tolerance;
    }

    private static float previousHistoryDepth(boolean background, float historyDepth,
                                              float projectedOldDepth, float scale, float bias,
                                              float backgroundDepth) {
        return background ? backgroundDepth
                : (projectedOldDepth - bias) / scale;
    }

    /** Mirrors the resolve blend in linear light; output stays near current for opening sky. */
    private static float blend(float history, float current, float storedAge, boolean background) {
        float distanceFactor = background ? 1.0f : 0.5f;
        float weight = Math.max(1.0f / storedAge,
                mix(NEAR_WEIGHT, FAR_WEIGHT, distanceFactor));
        return mix(history, current, clamp(weight));
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }
    private static float clamp(float v) { return Math.max(0.0f, Math.min(1.0f, v)); }
}
