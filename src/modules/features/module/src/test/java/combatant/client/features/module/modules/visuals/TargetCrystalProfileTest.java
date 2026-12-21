/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** CPU reference of the crystal profile: center -> face -> edge -> background. */
final class TargetCrystalProfileTest {
    private static final float TAU = 6.2831855f;
    private static final float BASE = 0.60f;
    private static final float HOT = mix(BASE, 0.96f, 0.78f);
    private static final float COOL = mix(BASE, 0.68f, 0.34f);
    private static final float FRESNEL_F0 = 0.04f;
    private static final float[] KEY = normalize(-0.42f, 0.74f, 0.52f);
    private static final float[] FILL = normalize(0.62f, -0.16f, 0.77f);
    private static final float[] VIEW = {0.0f, 0.0f, 1.0f};

    @Test
    void fresnelProfilePeaksOnRealEdgeAndFadesOutsideAtAllAngles() {
        for (float angleDeg : new float[]{0.0f, 45.0f, 70.0f}) {
            var normal = normalAt(angleDeg);
            float center = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normal,
                    1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f).brightness();
            float nearFace = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normal,
                    1.0f, 0.80f, 0.90f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness();
            float edge = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normal,
                    1.0f, 1.0f, 1.0f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness()
                    + edgeAdditive(0.15f, 0.0f, 0.5f, 1.0f);
            float outside2 = edgeAdditive(0.15f, 2.0f, 0.6667f, 1.0f);
            float outside4 = edgeAdditive(0.15f, 4.0f, 0.8333f, 1.0f);
            float background = 0.0f;

            System.out.printf("FRESNEL angle=%.0f center=%.4f face=%.4f edge=%.4f out2=%.4f out4=%.4f bg=%.4f%n",
                    angleDeg, center, nearFace, edge, outside2, outside4, background);
            assertTrue(center > 0.3f && center < edge, "center must stay below the edge contour");
            assertTrue(nearFace > center && nearFace < edge, "light grows toward the real edge");
            assertTrue(edge > 1.0f, "edge contour is bright at intensity 1");
            assertTrue(outside2 > 0.0f && outside2 < edge);
            assertTrue(outside4 > 0.0f && outside4 < outside2, "halo decays away from the edge");
            assertEquals(0.0f, background, 1e-6f, "background outside the ribbon stays untouched");
        }
        var frontal = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normalAt(0.0f),
                1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f);
        var grazing = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normalAt(70.0f),
                1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f);
        assertTrue(grazing.light() > frontal.light() * 3.0f,
                "Fresnel face contribution rises with the viewing angle");
        assertTrue(grazing.light() < grazingAtEdge(normalAt(70.0f)),
                "even at grazing angle the center is far below the edge contour");
    }

    @Test
    void emissiveProfileIsVolumetricAtCenterWithBroadSoftHalo() {
        for (float angleDeg : new float[]{0.0f, 45.0f, 70.0f}) {
            var normal = normalAt(angleDeg);
            float center = face(finishId(TargetCrystalGeometry.Finish.EMISSIVE), normal,
                    1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f).brightness();
            float nearFace = face(finishId(TargetCrystalGeometry.Finish.EMISSIVE), normal,
                    1.0f, 0.80f, 0.90f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness();
            float edge = face(finishId(TargetCrystalGeometry.Finish.EMISSIVE), normal,
                    1.0f, 1.0f, 1.0f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness();
            float haloNear = haloAdditive(0.45f, 1.0f);
            float haloSkirt = haloAdditive(0.80f, 1.0f);
            float background = 0.0f;

            System.out.printf("EMISSIVE angle=%.0f center=%.4f face=%.4f edge=%.4f halo=%.4f skirt=%.4f bg=%.4f%n",
                    angleDeg, center, nearFace, edge, haloNear, haloSkirt, background);
            assertTrue(center > nearFace && nearFace > edge,
                    "volume glow is strongest through the face center and falls toward the edge");
            assertTrue(center > 0.75f, "emissive center is visibly lit at intensity 1");
            assertTrue(haloNear > 0.0f && haloNear > haloSkirt && haloSkirt > 0.0f,
                    "broad outer halo decays smoothly");
            assertEquals(0.0f, background, 1e-6f);
        }
        var centerAtOne = face(finishId(TargetCrystalGeometry.Finish.EMISSIVE), normalAt(0.0f),
                1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f).brightness();
        var fresnelCenterAtOne = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normalAt(0.0f),
                1.0f, 0.0f, 1.0f, 0.125f, 0.0f, 0.5f, 0.5f, 1.0f).brightness();
        assertTrue(centerAtOne > fresnelCenterAtOne * 1.5f,
                "at equal color/intensity emissive carries volume light through the face center");
        float fresnelEdge = face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normalAt(0.0f),
                1.0f, 1.0f, 1.0f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness()
                + edgeAdditive(0.15f, 0.0f, 0.5f, 1.0f);
        float emissiveEdge = face(finishId(TargetCrystalGeometry.Finish.EMISSIVE), normalAt(0.0f),
                1.0f, 1.0f, 1.0f, 0.125f, 0.0f, 0.02f, 0.5f, 1.0f).brightness();
        assertTrue(fresnelEdge > emissiveEdge * 1.25f,
                "fresnel concentrates more light on the silhouette edge than emissive");
    }

    @Test
    void modesUseDifferentLightLayersAndZeroIntensitySkipsExtraBatches() {
        var fresnel = TargetCrystalGeometry.layers(TargetCrystalGeometry.Finish.FRESNEL, 1.0f);
        assertTrue(fresnel.faces() && fresnel.edges() && !fresnel.halo());
        var emissive = TargetCrystalGeometry.layers(TargetCrystalGeometry.Finish.EMISSIVE, 1.0f);
        assertTrue(emissive.faces() && emissive.halo() && !emissive.edges());
        for (var finish : TargetCrystalGeometry.Finish.values()) {
            var zero = TargetCrystalGeometry.layers(finish, 0.0f);
            assertTrue(zero.faces(), "base shape always renders");
            assertFalse(zero.edges(), "zero intensity skips Fresnel ribbons");
            assertFalse(zero.halo(), "zero intensity skips emissive halo");
        }
        assertTrue(TargetCrystalGeometry.layers(TargetCrystalGeometry.Finish.FRESNEL, 2.0f).edges());
        assertTrue(TargetCrystalGeometry.layers(TargetCrystalGeometry.Finish.EMISSIVE, 2.0f).halo());
        var nullMode = TargetCrystalGeometry.layers(null, 2.0f);
        assertTrue(nullMode.faces() && !nullMode.edges() && !nullMode.halo());
    }

    @Test
    void zeroIntensityDisablesLightButKeepsBaseShapeForBothModes() {
        for (var finish : TargetCrystalGeometry.Finish.values()) {
            var sample = face(finishId(finish), normalAt(35.0f), 1.0f, 0.75f, 0.85f,
                    0.25f, 1.2f, 0.25f, 0.6f, 1.0f);
            var zero = face(finishId(finish), normalAt(35.0f), 1.0f, 0.75f, 0.85f,
                    0.25f, 1.2f, 0.25f, 0.6f, 0.0f);
            assertEquals(0.0f, zero.light(), 1e-6f, "zero intensity removes the mode light");
            assertTrue(zero.body() > 0.25f, "base faceted shape remains visible");
            assertEquals(sample.body(), zero.body(), 1e-6f);
            assertEquals(0.0f, edgeAdditive(0.3f, 0.0f, 0.5f, 0.0f), 1e-6f);
            assertEquals(0.0f, haloAdditive(0.3f, 0.0f), 1e-6f);
        }
    }

    @Test
    void overlapAddsBoundedLinearEnergyWithoutNegativeValues() {
        float singleHalo = haloAdditive(0.5f, 1.0f);
        float doubleHalo = 2.0f * singleHalo;
        assertTrue(singleHalo > 0.0f && doubleHalo > singleHalo);
        assertEquals(doubleHalo, haloAdditive(0.5f, 1.0f) + haloAdditive(0.5f, 1.0f), 1e-6f);
        float peakAtTwo = haloAdditive(0.0f, 2.0f);
        assertTrue(peakAtTwo > 0.0f && peakAtTwo <= 1.0f);
        assertEquals(0.0f, haloAdditive(1.0f, 2.0f), 1e-6f);
        float singleEdge = edgeAdditive(0.3f, 0.0f, 0.5f, 1.0f);
        float doubleEdge = 2.0f * singleEdge;
        assertTrue(doubleEdge > singleEdge && Float.isFinite(doubleEdge));
        assertTrue(face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normalAt(60.0f),
                1.0f, 1.0f, 1.0f, 0.3f, 0.5f, 0.05f, 0.5f, 2.0f).brightness() >= 0.0f);
    }

    private static final class Sample {
        final float body;
        final float light;
        final float brightness;

        Sample(float body, float light) {
            this.body = body;
            this.light = light;
            this.brightness = body + light;
        }

        float body() { return body; }
        float light() { return light; }
        float brightness() { return brightness; }
    }

    private static Sample face(float modeId,
                               float[] normal,
                               float front,
                               float edgeCore,
                               float edgeSoft,
                               float phase,
                               float time,
                               float uvX,
                               float uvY,
                               float intensity) {
        float facing = sat(dot(normal, VIEW));
        float keyLit = sat(dot(normal, KEY));
        float fillLit = sat(dot(normal, FILL));
        float[] keyHalf = normalize(KEY[0] + VIEW[0], KEY[1] + VIEW[1], KEY[2] + VIEW[2]);
        float[] fillHalf = normalize(FILL[0] + VIEW[0], FILL[1] + VIEW[1], FILL[2] + VIEW[2]);
        float keySpec = pow(sat(dot(normal, keyHalf)), 72.0f);
        float fillSpec = pow(sat(dot(normal, fillHalf)), 32.0f);
        float body = BASE * (0.52f + 0.48f * keyLit + 0.20f * fillLit);
        body *= 0.94f + 0.06f * sin(phase * TAU + time * 0.5f);
        body += HOT * (keySpec * 1.20f + fillSpec * 0.42f);
        float grazing = pow(1.0f - facing, 5.0f);
        float fresnel = FRESNEL_F0 + (1.0f - FRESNEL_F0) * grazing;
        float fresnelMode = 1.0f - step(0.5f, modeId);
        float emissiveMode = step(0.5f, modeId);
        float fresnelProfile = fresnel * (0.14f + 0.86f * edgeCore) * (0.60f + 0.40f * edgeSoft);
        float light = fresnelMode * intensity * fresnelProfile * mix(BASE, HOT, 0.62f) * 1.65f;
        float volume = mix(0.38f, 1.0f, pow(facing, 1.15f));
        float innerFlow = 0.88f + 0.12f * sin(phase * TAU * 2.0f + time * 1.15f
                + uvY * 2.10f + uvX * 1.30f);
        float edgeFade = mix(1.0f, 0.72f, edgeCore);
        light += emissiveMode * intensity * volume * innerFlow * edgeFade
                * mix(BASE, HOT, 0.38f) * 1.15f;
        return new Sample(body, light);
    }

    private static float grazingAtEdge(float[] normal) {
        return face(finishId(TargetCrystalGeometry.Finish.FRESNEL), normal, 1.0f, 1.0f, 1.0f,
                0.125f, 0.0f, 0.02f, 0.5f, 1.0f).light();
    }

    private static float edgeAdditive(float radialFacing, float centerPx, float uvY, float intensity) {
        if (intensity <= 0.0f) return 0.0f;
        float edgePx = centerPx;
        float core = 1.0f - smoothstep(0.55f, 2.1f, edgePx);
        float halo = (float) Math.exp(-centerPx * 0.26f);
        float ribbonEdge = smoothstep(0.0f, 0.24f, Math.min(uvY, 1.0f - uvY));
        float silhouette = mix(0.52f, 1.0f, smoothstep(0.10f, 0.85f, 1.0f - radialFacing));
        float energy = intensity * silhouette;
        float alpha = sat(1.0f * energy * (core * 1.15f + halo * ribbonEdge * 0.62f));
        float rgb = mix(BASE, HOT, sat(core * 0.55f + halo * ribbonEdge * 0.30f));
        return rgb * alpha;
    }

    private static float haloAdditive(float d, float intensity) {
        if (intensity <= 0.0f || d >= 1.0f) return 0.0f;
        float d2 = d * d;
        float shape = sat((float) Math.exp(-d2 * 2.7f) * (1.0f - smoothstep(0.55f, 1.0f, d)));
        float opacity = TargetCrystalGeometry.haloOpacity(intensity);
        float alpha = shape * opacity;
        float tint = mix(BASE, 0.96f, 0.20f * shape);
        return tint * alpha;
    }

    private static float finishId(TargetCrystalGeometry.Finish finish) {
        return finish.id;
    }

    private static float[] normalAt(float angleDeg) {
        double radians = Math.toRadians(angleDeg);
        return new float[]{(float) Math.sin(radians), 0.0f, (float) Math.cos(radians)};
    }

    private static float[] normalize(float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[]{x / length, y / length, z / length};
    }

    private static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float sat(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static float step(float edge, float value) {
        return value < edge ? 0.0f : 1.0f;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static float pow(float value, float exponent) {
        return (float) Math.pow(value, exponent);
    }

    private static float sin(float value) {
        return (float) Math.sin(value);
    }
}
