/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement.speed;

import net.minecraft.world.phys.Vec3;

/**
 * Tick-scoped handoff between a speed mode that wants to jump on the ground
 * and the movement-input / player-jump / SELF-move hooks that run later in
 * the same client tick.
 *
 * <p>A direct {@code jumpFromGround()} call from the tick-start handler leaves
 * the 26.2 input packet without a jump flag, which Grim/Vulcan treat as a
 * simulation violation. Requesting the input flag first and only then applying
 * the matching jump velocity keeps the input packet and motion in one tick.</p>
 */
public final class AutoJumpInput {
    private boolean requested;
    private boolean inputApplied;
    private boolean jumpApplied;
    private boolean correctionApplied;
    private float motion = Float.NaN;
    private Vec3 horizontal;

    public void reset() {
        requested = false;
        inputApplied = false;
        jumpApplied = false;
        correctionApplied = false;
        motion = Float.NaN;
        horizontal = null;
    }

    /**
     * Requests a grounded jump for this tick.
     *
     * @param motion     jump power override, or NaN to keep vanilla jump power
     * @param horizontal horizontal velocity to restore after the jump, or null
     */
    public void request(float motion, Vec3 horizontal) {
        requested = true;
        inputApplied = false;
        jumpApplied = false;
        correctionApplied = false;
        this.motion = Float.isFinite(motion) ? motion : Float.NaN;
        this.horizontal = finite(horizontal) ? horizontal : null;
    }

    /**
     * Marks the jump input flag when the request is still eligible.
     *
     * @return true when the caller must set the movement input's jump flag
     */
    public boolean requestInput(boolean allowed, boolean onGround) {
        if (!requested) return false;
        if (!allowed || !onGround) {
            reset();
            return false;
        }
        inputApplied = true;
        return true;
    }

    /**
     * Confirms that vanilla is about to execute the requested jump.
     *
     * @return true once per request, so the jump power override is applied once
     */
    public boolean onPlayerJump() {
        if (!requested || !inputApplied || jumpApplied) return false;
        jumpApplied = true;
        return true;
    }

    public boolean hasMotionOverride() {
        return Float.isFinite(motion);
    }

    public float motion() {
        return motion;
    }

    public Vec3 horizontal() {
        return horizontal;
    }

    /** Horizontal compensation is needed only after an actual jumped tick. */
    public boolean needsHorizontalCorrection() {
        return requested && inputApplied && jumpApplied && !correctionApplied && horizontal != null;
    }

    public void markHorizontalCorrected() {
        correctionApplied = true;
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x)
                && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}