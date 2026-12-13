/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import java.util.Objects;

/** Shared immutable keyframe clip with independent delay, repeat, direction and fill. */
public record ScalarKeyframe(ScalarKeyframeClip clip, PlaybackTiming timing) implements ScalarTimedTrack {
    public ScalarKeyframe {
        Objects.requireNonNull(clip);
        Objects.requireNonNull(timing);
        if (clip.durationNanos() != timing.durationNanos()) {
            throw new IllegalArgumentException("Timing duration must match the keyframe clip");
        }
    }

    @Override public float sample(long elapsedNanos) {
        long time = timing.directedTimeNanos(elapsedNanos);
        return time < 0L ? Float.NaN : clip.sample(time);
    }

    /**
     * Samples with a caller-owned cursor column. Cursor belongs to one activation;
     * it is only a search hint, so jumps, repeats and reversed segments remain valid.
     */
    public float sample(long elapsedNanos, int[] cursors, int index) {
        long time = timing.directedTimeNanos(elapsedNanos);
        if (time < 0L) return Float.NaN;
        int key = clip.keyAt(time, cursors[index]);
        float value = clip.sample(time, key);
        cursors[index] = key;
        return value;
    }

    @Override public float terminalValue() {
        return timing.terminalProgress() == 0.0 ? clip.firstValue() : clip.lastValue();
    }
}
