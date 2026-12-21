/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import java.util.Objects;

/** Immutable admission definition shared by scalar animation consumers. */
public sealed interface ScalarPlayback permits ScalarPlayback.Timed, ScalarPlayback.Spring, ScalarPlayback.Exponential {
    /** Directed endpoint or asymptote; an infinite timed definition has no endpoint. */
    float terminalValue();

    record Timed(ScalarTimedTrack definition) implements ScalarPlayback {
        public Timed { Objects.requireNonNull(definition); }
        @Override public float terminalValue() { return definition.terminalValue(); }
    }

    record Spring(ScalarSpring definition, double positionTolerance, double velocityTolerance)
            implements ScalarPlayback {
        public Spring {
            Objects.requireNonNull(definition);
            finiteFloat(definition.from());
            finiteFloat(definition.target());
            definition.canSettle(0L, positionTolerance, velocityTolerance);
        }
        @Override public float terminalValue() { return finiteFloat(definition.target()); }
    }

    record Exponential(ScalarExponential definition, double positionTolerance, double velocityTolerance)
            implements ScalarPlayback {
        public Exponential {
            Objects.requireNonNull(definition);
            finiteFloat(definition.from());
            finiteFloat(definition.target());
            definition.canSettle(0L, positionTolerance, velocityTolerance);
        }
        @Override public float terminalValue() { return finiteFloat(definition.target()); }
    }

    private static float finiteFloat(double value) {
        float result = (float) value;
        if (!Float.isFinite(result)) throw new IllegalArgumentException("Animation endpoint outside finite float range");
        return result;
    }
}
