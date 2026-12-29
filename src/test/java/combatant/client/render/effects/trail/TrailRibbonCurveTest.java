/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TrailRibbonCurveTest {
    private static List<Vector3f> points() {
        return List.of(
                new Vector3f(0f, 0f, 0f),
                new Vector3f(0f, 1f, 0f),
                new Vector3f(1f, 1f, 0f),
                new Vector3f(1.5f, 2f, 0.5f)
        );
    }

    @Test
    void samplesEndpointsAndTangentsConsistentlyAcrossRepeatedCalls() {
        var curve = new TrailRibbonCurve(points());
        var out = new Vector3f();
        var repeated = new Vector3f();
        var tangent = new Vector3f();

        curve.sample(0f, out);
        assertEquals(0f, out.distance(new Vector3f(0f, 0f, 0f)), 1e-4f);
        curve.sample(1f, out);
        assertEquals(0f, out.distance(new Vector3f(1.5f, 2f, 0.5f)), 1e-4f);
        curve.sample(-2f, out);
        curve.sample(0f, repeated);
        assertEquals(0f, out.distance(repeated), 1e-5f);
        curve.sample(3f, out);
        curve.sample(1f, repeated);
        assertEquals(0f, out.distance(repeated), 1e-5f);

        curve.sample(0.37f, out);
        curve.tangent(0.37f, tangent);
        assertTrue(Float.isFinite(tangent.x) && Float.isFinite(tangent.y) && Float.isFinite(tangent.z));
        assertTrue(tangent.lengthSquared() > 0f);
        curve.sample(0.37f, repeated);
        assertEquals(out.x, repeated.x, 0f);
        assertEquals(out.y, repeated.y, 0f);
        assertEquals(out.z, repeated.z, 0f);

        curve.sample(0.25f, out);
        curve.sample(0.5f, repeated);
        var chord = new Vector3f(repeated).sub(out);
        curve.tangent(0.375f, tangent);
        assertTrue(tangent.dot(chord) > 0f);
        assertTrue(curve.totalLength() > 2f);
    }

    @Test
    void lockWorldUpFlattensTangentAndUsesHorizontalFallback() {
        var vertical = new TrailRibbonCurve(List.of(
                new Vector3f(0f, 0f, 0f),
                new Vector3f(0f, 1f, 0f),
                new Vector3f(0f, 2f, 0f)
        ), true);
        var tangent = new Vector3f();
        vertical.tangent(0.5f, tangent);
        assertEquals(0f, tangent.y, 0f);
        assertEquals(1f, tangent.x, 1e-5f);
        assertEquals(0f, tangent.z, 1e-5f);

        var sloped = new TrailRibbonCurve(points(), true);
        sloped.tangent(0.4f, tangent);
        assertEquals(0f, tangent.y, 0f);
        assertTrue(tangent.lengthSquared() > 0f);
    }

    @Test
    void rejectsNullDegenerateAndNonFiniteInputs() {
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(null));
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(List.of(new Vector3f())));
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(List.of(
                new Vector3f(), new Vector3f())));
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(List.of(
                new Vector3f(), new Vector3f(Float.NaN, 0f, 0f))));
        assertThrows(IllegalArgumentException.class, () -> new TrailRibbonCurve(
                java.util.Arrays.asList(new Vector3f(), null)));
    }
}
