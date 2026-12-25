/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.weather;

import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WeatherColumnCullingTest {
    @Test
    void columnsInFrontOfCameraStayVisible() {
        Frustum frustum = cameraLookingNegativeZ();
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, -10, -2.0, 2.0));
        assertFalse(WeatherColumnCulling.shouldCull(frustum, -4, -12, -6.0, 4.0));
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, -10, 4.0, -4.0));
    }

    @Test
    void columnsBehindOrBeyondTheFrustumAreCulled() {
        Frustum frustum = cameraLookingNegativeZ();
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 0, 10, -2.0, 2.0));
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 0, -400, -2.0, 2.0));
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 200, -10, -2.0, 2.0));
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 0, -10, 40.0, 50.0));
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 0, -10, -50.0, -40.0));
    }

    @Test
    void missingOrNonFiniteBoundsStayVisible() {
        Frustum frustum = cameraLookingNegativeZ();
        assertFalse(WeatherColumnCulling.shouldCull(null, 0, 10, -2.0, 2.0));
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, 10, Double.NaN, 2.0));
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, 10, -2.0, Double.POSITIVE_INFINITY));
    }

    @Test
    void radiusBoundsContainTheColumnRange() {
        Frustum frustum = cameraLookingNegativeZ();
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, -10, 0, 10));
        assertTrue(WeatherColumnCulling.shouldCull(frustum, 0, 10, 0, 10));
        assertFalse(WeatherColumnCulling.shouldCull(frustum, 0, 10, 0, 0));
        assertFalse(WeatherColumnCulling.shouldCull(null, 0, 10, 0, 10));
    }

    private static Frustum cameraLookingNegativeZ() {
        Matrix4f view = new Matrix4f();
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0),
                16.0f / 9.0f, 0.05f, 256.0f);
        Frustum frustum = new Frustum(view, projection);
        frustum.prepare(0.0, 0.0, 0.0);
        return frustum;
    }
}
