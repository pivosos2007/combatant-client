/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.driver.ExponentialDriver;
import combatant.client.runtime.animation.driver.SpringDriver;

import java.util.Objects;

/** Retarget instructions for an already admitted physical scalar trajectory. */
public sealed interface ScalarRetarget permits ScalarRetarget.Spring, ScalarRetarget.Smoothing, ScalarRetarget.Decay {
    record Spring(SpringDriver driver, double target, double positionTolerance, double velocityTolerance)
            implements ScalarRetarget {
        public Spring {
            Objects.requireNonNull(driver);
            validateTarget(target);
            validateTolerances(positionTolerance, velocityTolerance);
        }
    }

    /** Preserves position; the new rate and target determine velocity. */
    record Smoothing(ExponentialDriver driver, double target, double positionTolerance, double velocityTolerance)
            implements ScalarRetarget {
        public Smoothing {
            Objects.requireNonNull(driver);
            validateTarget(target);
            validateTolerances(positionTolerance, velocityTolerance);
        }
    }

    /** Preserves accepted position and velocity; the new rate determines the asymptote. */
    record Decay(ExponentialDriver driver, double positionTolerance, double velocityTolerance)
            implements ScalarRetarget {
        public Decay {
            Objects.requireNonNull(driver);
            validateTolerances(positionTolerance, velocityTolerance);
        }
    }

    private static void validateTarget(double target) {
        if (!Float.isFinite((float) target)) throw new IllegalArgumentException("Non-finite scalar target");
    }

    private static void validateTolerances(double position, double velocity) {
        if (!Double.isFinite(position) || position <= 0.0 || !Double.isFinite(velocity) || velocity <= 0.0)
            throw new IllegalArgumentException("Invalid physical retarget tolerances");
    }
}
