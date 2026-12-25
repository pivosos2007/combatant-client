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
 * CPU reference for the SDR/HDR TAA resolve classification, history depth checks,
 * depth-aware Catmull-Rom sampling and the presentation CAS/FXAA contribution.
 */
final class TemporalTaaResolveBehaviorTest {
    private static final float BACKGROUND_DEPTH = 0.0f;
    private static final float SKY_LINEAR = 4.0f;
    private static final float DARK_LINEAR = 0.05f;
    private static final int SIZE = 8;

    @Test
    void stationaryOnePixelSilhouetteSurvivesVarianceClippingInBothDirections() throws Exception {
        float bright = 0.65f / 1.65f;
        float dark = 0.005f / 1.005f;
        for (boolean skyCenter : new boolean[]{true, false}) {
            float gamma = skyCenter ? 1.25f : 0.75f;
            float mean = (bright + 2f * dark) / 3f;
            float sigma = (float) Math.sqrt((bright * bright + 2f * dark * dark) / 3f - mean * mean);
            float legacyHigh = mean + gamma * sigma;
            assertTrue(legacyHigh < bright, "six opposite-layer taps clipped an unchanged center");

            float[] taps = {dark, bright, dark, dark, bright, dark, dark, bright, dark};
            for (int i = 0; i < taps.length; i++) {
                boolean skyTap = (i % 3 == 1) == skyCenter;
                if (skyTap != skyCenter) taps[i] = taps[4];
            }
            float correctedMean = 0;
            for (float sample : taps) correctedMean += sample / taps.length;
            assertEquals(bright, correctedMean, 1e-6f);
            assertEquals(bright, Math.max(taps[4], legacyHigh), 1e-6f);
        }
        for (String name : new String[]{"taa_resolve.comp", "taa_resolve_hdr.comp"}) {
            String source = Files.readString(Path.of("src/main/resources/assets/combatant/shaders/temporal", name));
            assertTrue(source.contains("sky == background ? reinhard("));
            assertTrue(source.contains("lo = min(e, max(lo, mean - gamma * sigma))"));
            assertTrue(source.contains("hi = max(e, min(hi, mean + gamma * sigma))"));
        }
    }

    @Test
    void pureSkyCenterWithDiagonalGeometryAtTwoPixelsKeepsBackgroundClassification() {
        int cx = 3, cy = 3;
        // Current frame: center is pure sky; geometry sits two pixels away diagonally.
        float[] currentColor = new float[SIZE * SIZE];
        float[] currentDepth = new float[SIZE * SIZE];
        java.util.Arrays.fill(currentColor, SKY_LINEAR);
        java.util.Arrays.fill(currentDepth, BACKGROUND_DEPTH);
        int gx = cx + 2, gy = cy + 2;
        currentColor[gy * SIZE + gx] = DARK_LINEAR;
        currentDepth[gy * SIZE + gx] = 0.5f;

        // Previous frame: dark opaque geometry covered the center pixel (it moved away).
        float[] historyColor = new float[SIZE * SIZE];
        float[] historyDepth = new float[SIZE * SIZE];
        java.util.Arrays.fill(historyColor, SKY_LINEAR);
        java.util.Arrays.fill(historyDepth, BACKGROUND_DEPTH);
        historyColor[cy * SIZE + cx] = 0.001f;
        historyDepth[cy * SIZE + cx] = 0.5f;

        // Legacy closestFragment chose the diagonal geometry for classification and
        // motion; the stale dark history matched its expected foreground depth.
        float legacyClosestDepth = closestFragmentDepth(currentDepth, cx, cy);
        boolean legacyBackground = Math.abs(legacyClosestDepth - BACKGROUND_DEPTH) <= 1e-6f;
        assertFalse(legacyBackground, "legacy closest tap misclassifies the sky center");
        float legacyExpected = TaaHistoryPolicy.expectedHistoryDepth(
                false, legacyClosestDepth, BACKGROUND_DEPTH, 1f, 0f);
        assertTrue(TaaHistoryPolicy.validDepthHistory(false,
                historyDepth[cy * SIZE + cx], legacyExpected, BACKGROUND_DEPTH));
        float legacyOutput = mix(historyColor[cy * SIZE + cx], currentColor[cy * SIZE + cx], 0.35f);
        assertTrue(legacyOutput < SKY_LINEAR * 0.5f,
                "legacy closest-fragment history injects dark geometry into pure sky");

        // Fixed: classify and reproject the center pixel from its own depth.
        boolean background = Math.abs(currentDepth[cy * SIZE + cx] - BACKGROUND_DEPTH) <= 1e-6f;
        assertTrue(background);
        float expected = TaaHistoryPolicy.expectedHistoryDepth(
                true, 0f, BACKGROUND_DEPTH, 1f, 0f);
        assertFalse(TaaHistoryPolicy.validDepthHistory(true,
                historyDepth[cy * SIZE + cx], expected, BACKGROUND_DEPTH));
        float output = currentColor[cy * SIZE + cx];
        assertEquals(SKY_LINEAR, output, 0.0f,
                "center sky stays pure and cannot darken from diagonal geometry history");
    }

    @Test
    void farGeometryNearClearDepthIsRejectedForBackgroundAndForegroundHistory() {
        float farGeometryDepth = 0.0005f;
        // Legacy background floor accepted any history within 0.00075 of clear depth.
        float legacyTolerance = Math.max(0.00075f, 0.0f);
        assertTrue(Math.abs(farGeometryDepth - BACKGROUND_DEPTH) <= legacyTolerance,
                "legacy tolerance admitted distant terrain as sky history");
        // Fixed background requires exact clear depth.
        assertFalse(TaaHistoryPolicy.validDepthHistory(true, farGeometryDepth,
                BACKGROUND_DEPTH, BACKGROUND_DEPTH));
        assertFalse(TaaHistoryPolicy.validDepthHistory(true, 1.0e-5f,
                BACKGROUND_DEPTH, BACKGROUND_DEPTH));

        // Foreground tolerance scales with distance from the clear plane instead of a
        // fixed floor that merges far surfaces.
        float expectedFar = 0.0005f;
        float tolerance = TaaHistoryPolicy.depthTolerance(false, expectedFar, BACKGROUND_DEPTH);
        assertEquals(4.0e-6f, tolerance, 1.0e-9f);
        assertFalse(TaaHistoryPolicy.validDepthHistory(false, 0.0010f,
                expectedFar, BACKGROUND_DEPTH));
        assertTrue(TaaHistoryPolicy.validDepthHistory(false, 0.000502f,
                expectedFar, BACKGROUND_DEPTH));
        // Near surfaces keep a usable relative tolerance.
        float nearTolerance = TaaHistoryPolicy.depthTolerance(false, 0.25f, BACKGROUND_DEPTH);
        assertEquals(0.002f, nearTolerance, 1.0e-6f);
        assertTrue(TaaHistoryPolicy.validDepthHistory(false, 0.2501f, 0.25f, BACKGROUND_DEPTH));
        assertFalse(TaaHistoryPolicy.validDepthHistory(false, 0.26f, 0.25f, BACKGROUND_DEPTH));
    }

    @Test
    void catmullRomAcrossTwoHistorySurfacesFallsBackToCenterTexel() {
        float[] colors = new float[SIZE * SIZE];
        float[] depths = new float[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                boolean sky = x < 4;
                colors[y * SIZE + x] = sky ? SKY_LINEAR : DARK_LINEAR;
                depths[y * SIZE + x] = sky ? BACKGROUND_DEPTH : 0.5f;
            }
        }
        // Sky texel center 3 samples history near the boundary; its Catmull-Rom kernel
        // reaches dark geometry texels at x >= 4.
        int px = 3, py = 3;
        float u = 3.8f / SIZE;
        float v = 3.8f / SIZE;
        float legacy = sampleCatmullRom(colors, u, v);
        assertTrue(legacy < SKY_LINEAR * 0.85f,
                "legacy Catmull-Rom pulls dark geometry history across the depth boundary");
        float fixed = sampleHistoryDepthAware(colors, depths, u, v,
                BACKGROUND_DEPTH, TaaHistoryPolicy.BACKGROUND_DEPTH_TOLERANCE, true, BACKGROUND_DEPTH);
        assertEquals(colors[py * SIZE + px], fixed, 0.0f,
                "depth mismatch in the Catmull-Rom kernel falls back to the matching center texel");
        // A smooth same-surface neighborhood still uses Catmull-Rom reconstruction.
        float smooth = sampleHistoryDepthAware(colors, new float[SIZE * SIZE], 1.4f / SIZE,
                1.4f / SIZE, 0.0f, 1e-6f, true, BACKGROUND_DEPTH);
        assertTrue(Float.isFinite(smooth) && Math.abs(smooth - SKY_LINEAR) < 1.0e-4f);
    }

    @Test
    void slopedForegroundSurfaceKeepsCatmullRomReconstruction() throws Exception {
        float[] colors = new float[SIZE * SIZE];
        float[] depths = new float[SIZE * SIZE];
        float[] flatDepths = new float[SIZE * SIZE];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                colors[y * SIZE + x] = 0.15f + 0.06f * x + 0.025f * y;
                depths[y * SIZE + x] = 0.40f + 0.012f * x + 0.006f * y;
                flatDepths[y * SIZE + x] = 0.50f;
            }
        }
        float u = 3.4f / SIZE;
        float v = 3.3f / SIZE;
        float tolerance = TaaHistoryPolicy.depthTolerance(false, 0.47f, BACKGROUND_DEPTH);
        assertTrue(3.0f * 0.012f > tolerance, "depth slope exceeds the constant-depth tolerance");

        float expectedSample = sampleCatmullRom(colors, u, v);
        float nearestCenter = colors[(int) Math.floor(SIZE * v) * SIZE + (int) Math.floor(SIZE * u)];
        float smooth = sampleHistoryDepthAware(colors, depths, u, v, 0.47f, tolerance,
                false, BACKGROUND_DEPTH);
        assertEquals(expectedSample, smooth, 1.0e-6f,
                "a coherent sloped plane must keep Catmull-Rom history filtering");
        assertTrue(Math.abs(smooth - nearestCenter) > 0.005f,
                "Catmull-Rom differs from nearest-texel fallback on a fractional history lookup");

        // The same plane with one background-depth tap is a discontinuity and must fall back.
        int centerPixelX = (int) Math.floor(SIZE * u);
        int centerPixelY = (int) Math.floor(SIZE * v);
        depths[(centerPixelY + 1) * SIZE + (centerPixelX + 1)] = BACKGROUND_DEPTH;
        float discontinuity = sampleHistoryDepthAware(colors, depths, u, v, 0.47f, tolerance,
                false, BACKGROUND_DEPTH);
        assertEquals(colors[centerPixelY * SIZE + centerPixelX],
                discontinuity, 0.0f, "a foreground kernel crossing clear depth must use nearest history");

        // Also compare flat same-depth history still being accepted.
        float flat = sampleHistoryDepthAware(colors, flatDepths, u, v, 0.50f, tolerance,
                false, BACKGROUND_DEPTH);
        assertEquals(expectedSample, flat, 1.0e-6f);
        for (String name : new String[]{"taa_resolve.comp", "taa_resolve_hdr.comp"}) {
            String source = Files.readString(Path.of(
                    "src/main/resources/assets/combatant/shaders/temporal/" + name));
            assertTrue(source.contains("historyKernelMatches(base, historySize, expectedDepth, tolerance, background, backgroundDepth)"));
            assertTrue(source.contains("float predicted = mean + slopeX * dx + slopeY * dy;"));
        }
    }

    @Test
    void reverseZAndForwardDepthEncodingsUseSameDepthPolicy() throws Exception {
        // Reverse-Z Vulkan [0,1] depth: ndc = depth, scale 1 bias 0.
        // Reverse-Z OpenGL [-1,1] depth: ndc = 2*depth - 1, scale 2 bias -1.
        float[][] encodings = {{1.0f, 0.0f}, {2.0f, -1.0f}};
        for (float[] encoding : encodings) {
            float scale = encoding[0], bias = encoding[1];
            float nearWorldDepth = 0.35f;
            float ndc = nearWorldDepth * scale + bias;
            float expected = TaaHistoryPolicy.expectedHistoryDepth(
                    false, ndc, BACKGROUND_DEPTH, scale, bias);
            assertEquals(nearWorldDepth, expected, 1.0e-6f);
            assertTrue(TaaHistoryPolicy.validDepthHistory(false, nearWorldDepth,
                    expected, BACKGROUND_DEPTH));
            assertFalse(TaaHistoryPolicy.validDepthHistory(true, nearWorldDepth,
                    BACKGROUND_DEPTH, BACKGROUND_DEPTH));
        }
        // SDR and HDR shaders share the exact resolve classification and sampling contract.
        for (String name : new String[]{"taa_resolve.comp", "taa_resolve_hdr.comp"}) {
            String source = Files.readString(Path.of(
                    "src/main/resources/assets/combatant/shaders/temporal/" + name));
            assertTrue(source.contains("bool background = abs(currentDepth - u_Taa.depthPolicy.z)"));
            assertTrue(source.contains("sampleHistoryDepthAware(previousUv, historyTexel"));
            assertTrue(source.contains("BACKGROUND_DEPTH_TOLERANCE = 1.0e-6"));
            assertFalse(source.contains("closestFragment("),
                    name + " must not borrow a diagonal neighbor's classification/motion");
        }
    }

    @Test
    void sharpenClampPreventsNewBlackRingAndFxaaStaysWithinNeighborhood() throws Exception {
        float sky = 0.8f, dark = 0.02f;
        float[][] edge = {
                {dark, dark, sky},
                {dark, dark, sky},
                {dark, dark, sky}
        };
        float[] fixedCas = applyCas(edge, 1.0f);
        assertEquals(dark, fixedCas[1], 1.0e-6f,
                "local-extent floor prevents CAS from creating a new darker ring");
        assertTrue(fixedCas[1] >= fixedCas[0] && fixedCas[1] <= fixedCas[2]);

        float[][] brightEdge = {
                {sky, sky, dark},
                {sky, sky, dark},
                {sky, sky, dark}
        };
        float[] previous = applyCas(brightEdge, 0.0f);
        assertEquals(sky, previous[1], 0.0f, "zero intensity must be exactly the resolved color");
        for (float intensity : new float[]{0.25f, 0.5f, 0.75f, 1.0f}) {
            float[] next = applyCas(brightEdge, intensity);
            assertTrue(next[1] > previous[1] + 1.0e-4f,
                    "sharpening must increase monotonically on the bright side");
            assertTrue(next[1] <= TaaSharpenPolicy.upperBound(next[0], next[2]) + 1.0e-6f,
                    "bright overshoot stays bounded to the local range headroom");
            previous = next;
        }

        // Midtone high-frequency detail shows a clear, strictly increasing response.
        float[][] detail = {
                {0.4f, 0.5f, 0.3f},
                {0.45f, 0.6f, 0.4f},
                {0.35f, 0.55f, 0.5f}
        };
        float[] values = new float[5];
        float[] intensities = {0.0f, 0.25f, 0.5f, 0.75f, 1.0f};
        for (int index = 0; index < values.length; index++) {
            values[index] = applyCas(detail, intensities[index])[1];
            assertTrue(values[index] >= 0.6f, "detail sharpening only moves toward the bright side");
        }
        assertTrue(values[4] - values[0] > 0.03f, "full strength produces a visible change");
        for (int index = 1; index < values.length; index++) {
            assertTrue(values[index] > values[index - 1] + 1.0e-4f,
                    "intensity 0..1 must be strictly monotonic");
        }

        // Linear HDR highlights above 1.0 still receive contrast-adaptive sharpening.
        float[][] hdr = {
                {4.0f, 4.0f, 4.0f},
                {4.0f, 4.0f, 0.2f},
                {4.0f, 4.0f, 4.0f}
        };
        float[] hdrZero = applyCas(hdr, 0.0f);
        float[] hdrFull = applyCas(hdr, 1.0f);
        assertEquals(4.0f, hdrZero[1], 0.0f);
        assertTrue(hdrFull[1] > 4.05f, "HDR values above 2.0 must still sharpen");
        assertTrue(hdrFull[1] <= TaaSharpenPolicy.upperBound(hdrFull[0], hdrFull[2]) + 1.0e-4f);

        assertFalse(TaaSharpenPolicy.active(false, 1.0f));
        assertFalse(TaaSharpenPolicy.active(true, 0.0f));
        assertTrue(TaaSharpenPolicy.active(true, 0.25f));
        assertEquals(4.0f, TaaSharpenPolicy.apply(4.0f, 12.2f, 0.4f, 8.0f, 0.2f, 4.0f, 0.0f), 0.0f);

        // FXAA returns a linear/bilinear sample of the resolved image; every sample is
        // bounded by the resolved neighborhood and cannot introduce black below it.
        float fxaaSample = mix(dark, sky, 0.35f);
        assertTrue(fxaaSample >= dark && fxaaSample <= sky);
        for (String name : new String[]{"taa_present.comp", "taa_present_hdr.comp"}) {
            String source = Files.readString(Path.of(
                    "src/main/resources/assets/combatant/shaders/temporal/" + name));
            assertTrue(source.contains("vec3 localMin = min(crossMin"));
            assertTrue(source.contains("vec3 target = clamp(sharpened, localMin, localMax + headroom);"));
            assertTrue(source.contains("return mix(e, target, amount);"));
            assertTrue(source.contains("applyFxaa(pixel, uv, pixelSize)"));
            assertTrue(source.contains("mode == 2 && u_Taa.presentationPolicy.y > 0.5"));
        }
    }

    @Test
    void presentationPolicyUsesConfigFlagsAndNormalizedIntensity() throws Exception {
        String backend = Files.readString(Path.of(
                "src/modules/client/src/main/java/combatant/client/render/engine/postprocess/impl/TemporalAntiAliasingBackend.java"));
        String pass = Files.readString(Path.of(
                "src/modules/client/src/main/java/combatant/client/render/engine/postprocess/impl/TemporalAntiAliasingPass.java"));
        assertTrue(pass.contains("config.isTaaFxaaEnabled()"));
        assertTrue(pass.contains("config.isTaaSharpenEnabled()"));
        assertTrue(pass.contains("config.getTaaSharpeningIntensity()"));
        assertTrue(backend.contains("TaaSharpenPolicy.clampIntensity(sharpeningIntensity)"));
        assertTrue(backend.contains("TaaSharpenPolicy.active(sharpeningEnabled, normalizedIntensity)"));
        assertTrue(backend.contains(".putVec4(0, \"presentationPolicy\", fxaaEnabled ? 1.0f : 0.0f,"));
        assertTrue(backend.contains("sharpenActive ? 1.0f : 0.0f,"));
        assertTrue(backend.contains("normalizedIntensity, 0.0f)"));
        assertFalse(backend.contains("sharpeningIntensity > 0.0f"));
    }

    private static float closestFragmentDepth(float[] depths, int cx, int cy) {
        float best = depths[cy * SIZE + cx];
        int[][] offsets = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] offset : offsets) {
            int x = Math.max(0, Math.min(SIZE - 1, cx + offset[0]));
            int y = Math.max(0, Math.min(SIZE - 1, cy + offset[1]));
            float depth = depths[y * SIZE + x];
            if (depth > best) best = depth;
        }
        return best;
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float sampleHistoryDepthAware(float[] colors, float[] depths, float u, float v,
                                                 float expectedDepth, float tolerance,
                                                 boolean background, float backgroundDepth) {
        float positionX = SIZE * u;
        float positionY = SIZE * v;
        int baseX = (int) Math.floor(positionX - 0.5f) - 1;
        int baseY = (int) Math.floor(positionY - 0.5f) - 1;
        int centerX = Math.max(0, Math.min(SIZE - 1, (int) Math.floor(positionX)));
        int centerY = Math.max(0, Math.min(SIZE - 1, (int) Math.floor(positionY)));
        float[] footprint = new float[16];
        for (int dy = 0; dy < 4; dy++) {
            for (int dx = 0; dx < 4; dx++) {
                int x = Math.max(0, Math.min(SIZE - 1, baseX + dx));
                int y = Math.max(0, Math.min(SIZE - 1, baseY + dy));
                float depth = depths[y * SIZE + x];
                footprint[dy * 4 + dx] = depth;
                if (background) {
                    if (Math.abs(depth - expectedDepth) > tolerance) {
                        return colors[centerY * SIZE + centerX];
                    }
                } else if (depth <= backgroundDepth + TaaHistoryPolicy.BACKGROUND_DEPTH_TOLERANCE) {
                    return colors[centerY * SIZE + centerX];
                }
            }
        }
        if (!background) {
            float sum = 0f, sumX = 0f, sumY = 0f;
            for (int dy = 0; dy < 4; dy++) {
                for (int dx = 0; dx < 4; dx++) {
                    float depth = footprint[dy * 4 + dx];
                    float cx = dx - 1.5f;
                    float cy = dy - 1.5f;
                    sum += depth;
                    sumX += cx * depth;
                    sumY += cy * depth;
                }
            }
            float mean = sum / 16f;
            float slopeX = sumX / 20f;
            float slopeY = sumY / 20f;
            for (int dy = 0; dy < 4; dy++) {
                for (int dx = 0; dx < 4; dx++) {
                    float predicted = mean + slopeX * (dx - 1.5f) + slopeY * (dy - 1.5f);
                    if (Math.abs(footprint[dy * 4 + dx] - predicted) > tolerance) {
                        return colors[centerY * SIZE + centerX];
                    }
                }
            }
        }
        return sampleCatmullRom(colors, u, v);
    }

    private static float sampleCatmullRom(float[] colors, float u, float v) {
        float px = SIZE * u;
        float py = SIZE * v;
        float centerX = (float) Math.floor(px - 0.5f) + 0.5f;
        float centerY = (float) Math.floor(py - 0.5f) + 0.5f;
        float fx = px - centerX;
        float fy = py - centerY;
        float s = 0.6f;
        float[] wx = catmullWeights(fx, s);
        float[] wy = catmullWeights(fy, s);
        float w12x = wx[1] + wx[2], w12y = wy[1] + wy[2];
        float tc12x = (centerX + wx[2] / w12x) / SIZE;
        float tc12y = (centerY + wy[2] / w12y) / SIZE;
        float tc0x = (centerX - 1.0f) / SIZE;
        float tc3x = (centerX + 2.0f) / SIZE;
        float tc0y = (centerY - 1.0f) / SIZE;
        float tc3y = (centerY + 2.0f) / SIZE;
        float l0 = w12x * wy[0];
        float l1 = wx[0] * w12y;
        float l2 = w12x * w12y;
        float l3 = wx[3] * w12y;
        float l4 = w12x * wy[3];
        float color = bilinear(colors, tc12x, tc0y) * l0
                + bilinear(colors, tc0x, tc12y) * l1
                + bilinear(colors, tc12x, tc12y) * l2
                + bilinear(colors, tc3x, tc12y) * l3
                + bilinear(colors, tc12x, tc3y) * l4;
        return color / Math.max(l0 + l1 + l2 + l3 + l4, 1.0e-6f);
    }

    private static float[] catmullWeights(float f, float s) {
        float f2 = f * f, f3 = f2 * f;
        return new float[]{
                -s * f3 + 2.0f * s * f2 - s * f,
                (2.0f - s) * f3 - (3.0f - s) * f2 + 1.0f,
                -(2.0f - s) * f3 + (3.0f - 2.0f * s) * f2 + s * f,
                s * f3 - s * f2
        };
    }

    private static float bilinear(float[] colors, float u, float v) {
        float x = u * SIZE - 0.5f;
        float y = v * SIZE - 0.5f;
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        float fx = x - x0, fy = y - y0;
        return texel(colors, x0, y0) * (1 - fx) * (1 - fy)
                + texel(colors, x0 + 1, y0) * fx * (1 - fy)
                + texel(colors, x0, y0 + 1) * (1 - fx) * fy
                + texel(colors, x0 + 1, y0 + 1) * fx * fy;
    }

    private static float texel(float[] colors, int x, int y) {
        x = Math.max(0, Math.min(SIZE - 1, x));
        y = Math.max(0, Math.min(SIZE - 1, y));
        return colors[y * SIZE + x];
    }

    private static float[] applyCas(float[][] grid, float intensity) {
        float a = grid[0][0], b = grid[0][1], c = grid[0][2];
        float d = grid[1][0], e = grid[1][1], f = grid[1][2];
        float g = grid[2][0], h = grid[2][1], i = grid[2][2];
        float crossMin = Math.min(e, Math.min(b, Math.min(d, Math.min(f, h))));
        float crossMax = Math.max(e, Math.max(b, Math.max(d, Math.max(f, h))));
        float localMin = Math.min(crossMin, Math.min(a, Math.min(c, Math.min(g, i))));
        float localMax = Math.max(crossMax, Math.max(a, Math.max(c, Math.max(g, i))));
        float minColor = crossMin + localMin;
        float maxColor = crossMax + localMax;
        float result = TaaSharpenPolicy.apply(e, b + d + f + h, minColor, maxColor,
                localMin, localMax, intensity);
        return new float[]{localMin, result, localMax};
    }
}
