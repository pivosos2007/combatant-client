/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.MovementInputEvent;
import net.minecraft.util.Mth;

/**
 * Shared movement-input and rotation invariants used by movement modules before
 * their input reaches vanilla movement prediction and the outgoing packets.
 */
public final class MovementInputRules {

    private MovementInputRules() {
    }

    /** A forced sneak input currently cannot coexist with a sprint input on vanilla prediction. */
    public static boolean canSprint(boolean sneaking, boolean usingItem) {
        return !sneaking && !usingItem;
    }

    public static boolean canSprint(boolean sneaking) {
        return !sneaking;
    }

    /** Clears sprint from an input event whenever the same tick sneaks. */
    public static void clearSprintWhenSneaking(MovementInputEvent event) {
        if (event != null && event.isSneak() && event.isSprint()) {
            event.setSprint(false);
        }
    }

    /**
     * Quantizes a camera turn to the configured mouse GCD grid and applies the same
     * anti-heuristic nudges as {@code Rotation#normalize}: large horizontal turns never
     * keep a zero pitch delta, and yaw deltas never land exactly on a 0.5 degree multiple.
     * Returns {@code [yaw, pitch]} with finite values and pitch clamped to [-90, 90].
     */
    public static float[] normalizeCameraRotation(
            float baseYaw,
            float basePitch,
            float targetYaw,
            float targetPitch,
            double gcd
    ) {
        float safeBaseYaw = Float.isFinite(baseYaw) ? baseYaw : 0.0f;
        float safeBasePitch = Float.isFinite(basePitch) ? clampPitch(basePitch) : 0.0f;
        float safeTargetYaw = Float.isFinite(targetYaw) ? targetYaw : safeBaseYaw;
        float safeTargetPitch = Float.isFinite(targetPitch) ? clampPitch(targetPitch) : safeBasePitch;

        float deltaYaw = Mth.wrapDegrees(safeTargetYaw - safeBaseYaw);
        float deltaPitch = safeTargetPitch - safeBasePitch;

        if (!Double.isFinite(gcd) || gcd <= 0.0) {
            float yaw = safeBaseYaw + deltaYaw;
            return new float[]{Float.isFinite(yaw) ? yaw : safeTargetYaw, safeTargetPitch};
        }

        float step = (float) gcd;
        if (!Float.isFinite(step) || step <= 0.0f) {
            float yaw = safeBaseYaw + deltaYaw;
            return new float[]{Float.isFinite(yaw) ? yaw : safeTargetYaw, safeTargetPitch};
        }

        float g1 = quantize(deltaYaw, step);
        float g2 = quantize(deltaPitch, step);

        // Vulcan Aim D/G: a large horizontal snap with an exactly unchanged pitch is suspicious.
        if (Math.abs(g1) > 2.75f && g2 == 0.0f && Math.abs(safeBasePitch) < 85.0f) {
            g2 = (deltaPitch >= 0.0f ? 1.0f : -1.0f) * step;
        }
        // Vulcan Aim B: yaw deltas that are exact multiples of 0.5 are flagged; nudge one GCD step.
        if (Math.abs(g1) > 0.0f && Math.abs(Math.IEEEremainder(g1, 0.5f)) < 1.0e-4f) {
            g1 += (g1 >= 0.0f ? 1.0f : -1.0f) * step;
        }

        float yaw = safeBaseYaw + g1;
        if (!Float.isFinite(yaw)) {
            yaw = safeTargetYaw;
        }
        return new float[]{yaw, clampPitch(safeBasePitch + g2)};
    }

    private static float quantize(float delta, float step) {
        return Math.round(delta / step) * step;
    }

    private static float clampPitch(float pitch) {
        return Math.clamp(pitch, -90.0f, 90.0f);
    }
}
