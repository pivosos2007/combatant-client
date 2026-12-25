/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.world.phys.Vec3;

/**
 * Tick-scoped launch state for LongJump. The boost is applied from the
 * tick-start handler; the vanilla jump that runs later in the same tick must
 * keep the launch power and the SELF move must keep the launch horizontal
 * velocity instead of adding a second tick of sprint momentum.
 */
final class LongJumpLaunchState {
    private boolean pending;
    private double jumpMotion = Double.NaN;
    private Vec3 horizontal;

    void begin(double jumpMotion, Vec3 horizontal) {
        this.pending = true;
        this.jumpMotion = Double.isFinite(jumpMotion) ? jumpMotion : Double.NaN;
        this.horizontal = finite(horizontal) ? horizontal : null;
    }

    boolean pending() {
        return pending;
    }

    Vec3 horizontal() {
        return horizontal;
    }

    double overrideJumpMotion(double vanillaMotion) {
        return pending && Double.isFinite(jumpMotion) ? jumpMotion : vanillaMotion;
    }

    boolean consume() {
        if (!pending) return false;
        pending = false;
        jumpMotion = Double.NaN;
        horizontal = null;
        return true;
    }

    void reset() {
        pending = false;
        jumpMotion = Double.NaN;
        horizontal = null;
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x)
                && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}