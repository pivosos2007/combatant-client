/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.driver.SpringDriver;

import java.util.Objects;

/** Immutable scalar spring initial conditions, independent of the playback clock. */
public record ScalarSpring(SpringDriver driver, double from, double target, double initialVelocity) {
    public ScalarSpring {
        Objects.requireNonNull(driver, "driver").validateState(from, target, initialVelocity);
    }

    public void sample(long elapsedNanos, double[] output, int offset) {
        driver.sample(from, target, initialVelocity, elapsedNanos, output, offset);
    }

    public boolean canSettle(long elapsedNanos, double positionTolerance, double velocityTolerance) {
        return driver.canSettle(from, target, initialVelocity, elapsedNanos, positionTolerance, velocityTolerance);
    }

    /**
     * Creates a new definition at the interruption timestamp, retaining both position and velocity.
     * The caller anchors the new definition at that timestamp. This is a cold-path operation;
     * the caller provides two scratch slots to avoid a temporary array allocation.
     */
    public ScalarSpring retarget(long elapsedNanos, double nextTarget, double[] scratch, int offset) {
        return retarget(elapsedNanos, driver, nextTarget, scratch, offset);
    }

    /** Changes spring coefficients as well as target, preserving the sampled initial conditions. */
    public ScalarSpring retarget(long elapsedNanos, SpringDriver nextDriver, double nextTarget,
                                 double[] scratch, int offset) {
        Objects.requireNonNull(nextDriver, "nextDriver");
        if (!Double.isFinite(nextTarget)) throw new IllegalArgumentException("Non-finite spring target");
        sample(elapsedNanos, scratch, offset);
        return new ScalarSpring(nextDriver, scratch[offset], nextTarget, scratch[offset + 1]);
    }
}
