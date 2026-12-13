/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

import java.util.Objects;

/**
 * Immutable scalar tween definition. Sampling arbitrary elapsed time does not mutate
 * playback or clocks. NaN denotes an absent contribution, never an admitted value.
 */
public record ScalarTween(float from, float to, PlaybackTiming timing, EasingCurve easing) implements ScalarTimedTrack {
    public ScalarTween {
        if (!Float.isFinite(from) || !Float.isFinite(to)) {
            throw new IllegalArgumentException("Non-finite tween endpoint");
        }
        Objects.requireNonNull(timing, "timing");
        Objects.requireNonNull(easing, "easing");
    }

    /**
     * Fill uses exact directed endpoints; active sampling preserves easing overshoot
     * and step jumps. Overflow is rejected by scalar interpolation.
     */
    public float sample(long elapsedNanos) {
        double progress = timing.progress(elapsedNanos);
        if (Double.isNaN(progress)) return Float.NaN;
        if (timing.phase(elapsedNanos) != PlaybackTiming.Phase.ACTIVE) {
            return endpoint(progress);
        }
        return ScalarInterpolation.lerp(from, to, easing.apply((float) progress));
    }

    /** Last directed endpoint, including when forwards fill is disabled. */
    public float terminalValue() { return endpoint(timing.terminalProgress()); }

    private float endpoint(double progress) { return progress == 0.0 ? from : to; }
}
