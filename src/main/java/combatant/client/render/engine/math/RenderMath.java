/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.math;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import combatant.client.render.engine.RenderState;

/**
 * Render interpolation and world-to-camera-relative position helpers.
 */
public enum RenderMath {
    ;

    /**
     * Interpolates arithmetically without clamping the fraction.
     *
     * @param a start value
     * @param b end value
     * @param t interpolation fraction; values outside [0, 1] extrapolate
     * @return interpolated value
     */
    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /**
     * Interpolates arithmetically without clamping the fraction.
     *
     * @param a start value
     * @param b end value
     * @param t interpolation fraction; values outside [0, 1] extrapolate
     * @return interpolated value
     */
    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /**
     * Obtains the entity position using its game-provided tick interpolation.
     *
     * @param e non-null entity
     * @param tickDelta partial-tick interpolation fraction
     * @return interpolated world-space position
     */
    public static Vec3 getLerpedPos(Entity e, float tickDelta) {
        return e.getPosition(tickDelta);
    }

    /**
     * Subtracts the current render-state camera origin from the interpolated
     * world position. The caller must use a camera origin from the intended view;
     * this operation does not apply view rotation or projection.
     *
     * @param e non-null entity
     * @param tickDelta partial-tick interpolation fraction
     * @return camera-relative world position
     */
    public static Vec3 getLerpedPosRelative(Entity e, float tickDelta) {
        Vec3 p = getLerpedPos(e, tickDelta);
        return p.subtract(RenderState.cameraPos);
    }

    /**
     * Approaches the target with exponential smoothing. A negative current value
     * is treated as an initialization sentinel and returns the target immediately.
     *
     * @param current current value; negative values bypass smoothing
     * @param target target value
     * @param dt elapsed time, negative values treated as zero
     * @param speed nonnegative finite response rate in inverse units of dt
     * @return updated value; speed zero leaves an initialized value unchanged
     */
    public static float smoothLerp(float current, float target, float dt, float speed) {
        if (current < 0.0f) return target;
        float t = 1.0f - (float) Math.exp(-speed * Math.max(0.0f, dt));
        return Mth.lerp(t, current, target);
    }
}
