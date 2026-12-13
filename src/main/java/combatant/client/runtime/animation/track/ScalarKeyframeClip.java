/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable scalar keys at strictly increasing, non-negative local nanoseconds,
 * starting at zero. Exact key timestamps select the stored key (including STEP).
 * Hermite tangents are derivatives in value units/second; outgoing and incoming
 * derivatives are scaled by segment seconds. A non-linear segment easing warps
 * the Hermite parameter and therefore changes its time derivative.
 */
public final class ScalarKeyframeClip {
    public static final int MAX_KEYS = 1 << 20;

    public enum Mode {
        STEP(1), LINEAR(2), CUBIC_HERMITE(3);
        private final byte code;
        Mode(int code) { this.code = (byte) code; }
    }

    private final long[] times;
    private final float[] values, incoming, outgoing;
    private final byte[] modes;
    private final EasingCurve[] easings;
    private final long estimatedRetainedBytes;

    /**
     * Each segment has one mode and easing. STEP requires LINEAR easing.
     * Both tangent arrays are required for any Hermite segment; otherwise both
     * may be null. All supplied arrays are copied and all values must be finite.
     */
    public ScalarKeyframeClip(long[] times, float[] values, Mode[] modes, EasingCurve[] easings,
                              float[] incoming, float[] outgoing) {
        int count = Objects.requireNonNull(times).length;
        if (count < 1 || count > MAX_KEYS || Objects.requireNonNull(values).length != count
                || Objects.requireNonNull(modes).length != count - 1
                || Objects.requireNonNull(easings).length != count - 1
                || (incoming == null) != (outgoing == null)
                || (incoming != null && (incoming.length != count || outgoing.length != count))) {
            throw new IllegalArgumentException("Invalid keyframe columns");
        }
        this.times = times.clone();
        this.values = values.clone();
        this.easings = easings.clone();
        this.incoming = incoming == null ? null : incoming.clone();
        this.outgoing = outgoing == null ? null : outgoing.clone();
        this.modes = new byte[count - 1];
        if (this.times[0] != 0L) throw new IllegalArgumentException("Keyframes must start at zero");
        for (int i = 0; i < count; i++) {
            if (i > 0 && this.times[i] <= this.times[i - 1]) {
                throw new IllegalArgumentException("Keyframe times must increase strictly");
            }
            if (!Float.isFinite(this.values[i]) || (this.incoming != null
                    && (!Float.isFinite(this.incoming[i]) || !Float.isFinite(this.outgoing[i])))) {
                throw new IllegalArgumentException("Non-finite keyframe value or tangent");
            }
        }
        long bytes = 512L + 40L * count;
        for (int i = 0; i < this.modes.length; i++) {
            Mode mode = Objects.requireNonNull(modes[i]);
            EasingCurve easing = Objects.requireNonNull(this.easings[i]);
            if (mode == Mode.STEP && easing != Easing.LINEAR) {
                throw new IllegalArgumentException("STEP cannot warp its segment time");
            }
            if (mode == Mode.CUBIC_HERMITE && this.incoming == null) {
                throw new IllegalArgumentException("Hermite requires tangents");
            }
            this.modes[i] = mode.code;
            bytes += 96L + (easing instanceof EasingCurve.Sampled sampled ? 4L * sampled.size() : 0L);
        }
        estimatedRetainedBytes = bytes;
    }

    /** Conservative logical ownership estimate; shared curves are charged per occurrence. */
    public long estimatedRetainedBytes() { return estimatedRetainedBytes; }

    public int keyCount() { return times.length; }
    public long durationNanos() { return times[times.length - 1]; }
    public float firstValue() { return values[0]; }
    public float lastValue() { return values[values.length - 1]; }

    /**
     * Lower key index for the clamped local time. Reuses a valid hint or its
     * adjacent segment; arbitrary seeks use binary search. The final key is a
     * valid index and does not have a following segment.
     */
    public int keyAt(long localNanos, int hint) {
        if (localNanos <= 0L) return 0;
        int last = times.length - 1;
        if (localNanos >= times[last]) return last;
        if (contains(hint, localNanos)) return hint;
        if (hint >= 0 && hint < last && contains(hint + 1, localNanos)) return hint + 1;
        if (hint > 0 && hint <= last && contains(hint - 1, localNanos)) return hint - 1;
        int found = Arrays.binarySearch(times, localNanos);
        return found >= 0 ? found : -found - 2;
    }

    private boolean contains(int key, long time) {
        return key >= 0 && key < times.length - 1 && times[key] <= time && time < times[key + 1];
    }

    public float sample(long localNanos) { return sample(localNanos, -1); }

    /** Samples with an optional lower-key hint; an invalid or stale hint is harmless. */
    public float sample(long localNanos, int hint) {
        if (localNanos <= 0L) return firstValue();
        if (localNanos >= durationNanos()) return lastValue();
        int key = keyAt(localNanos, hint);
        if (localNanos == times[key] || modes[key] == Mode.STEP.code) return values[key];
        long span = times[key + 1] - times[key];
        double t = (double) (localNanos - times[key]) / span;
        if (easings[key] != Easing.LINEAR) t = easings[key].apply((float) t);
        if (modes[key] == Mode.LINEAR.code) return ScalarInterpolation.lerp(values[key], values[key + 1], t);
        double seconds = span * 1.0e-9;
        double a = values[key], b = values[key + 1];
        double m0 = outgoing[key] * seconds, m1 = incoming[key + 1] * seconds;
        double t2 = t * t, t3 = t2 * t;
        double result = (2 * t3 - 3 * t2 + 1) * a + (t3 - 2 * t2 + t) * m0
                + (-2 * t3 + 3 * t2) * b + (t3 - t2) * m1;
        if (!Double.isFinite(result) || Math.abs(result) > Float.MAX_VALUE) {
            throw new IllegalArgumentException("Hermite result outside finite float range");
        }
        return (float) result;
    }
}
