/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import org.junit.jupiter.api.Test;

import static combatant.client.runtime.animation.track.ScalarKeyframeClip.Mode.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Direction.*;
import static combatant.client.runtime.animation.track.PlaybackTiming.Fill.*;
import static org.junit.jupiter.api.Assertions.*;

class ScalarKeyframeTest {
    @Test void exactKeysStepAndSegmentEasingAreIndependent() {
        var clip = new ScalarKeyframeClip(new long[]{0, 10, 20, 30}, new float[]{0, 10, 20, 30},
                new ScalarKeyframeClip.Mode[]{STEP, LINEAR, LINEAR},
                new EasingCurve[]{Easing.LINEAR, Easing.IN_QUAD, Easing.LINEAR}, null, null);
        assertEquals(0f, clip.sample(9));
        assertEquals(10f, clip.sample(10));
        assertEquals(12.5f, clip.sample(15));
        assertEquals(20f, clip.sample(20));
        assertEquals(25f, clip.sample(25));
        assertEquals(30f, clip.sample(100));
        assertEquals(0f, clip.sample(-1));
    }

    @Test void hermiteScalesOnlyAdjacentTangentsBySegmentSeconds() {
        var clip = new ScalarKeyframeClip(new long[]{0, 2_000_000_000L}, new float[]{0, 10},
                new ScalarKeyframeClip.Mode[]{CUBIC_HERMITE}, new EasingCurve[]{Easing.LINEAR},
                new float[]{99, 0}, new float[]{2, 99});
        assertEquals(5.5f, clip.sample(1_000_000_000L));
        assertEquals(10f, clip.sample(2_000_000_000L));
    }

    @Test void detachedArraysAndIndependentCursorsSurviveArbitrarySeeks() {
        long[] times = {0, 10, 20, 30, 40};
        float[] values = {0, 10, 20, 30, 40};
        var modes = new ScalarKeyframeClip.Mode[]{LINEAR, LINEAR, LINEAR, LINEAR};
        var easing = new EasingCurve[]{Easing.LINEAR, Easing.LINEAR, Easing.LINEAR, Easing.LINEAR};
        var clip = new ScalarKeyframeClip(times, values, modes, easing, null, null);
        times[1] = 100; values[2] = 100; modes[2] = STEP; easing[2] = Easing.IN_QUAD;
        var track = new ScalarKeyframe(clip, new PlaybackTiming(0, 40, 1, NORMAL, BOTH));
        int[] cursors = {-1, -1};
        assertEquals(35f, track.sample(35, cursors, 0));
        assertEquals(5f, track.sample(5, cursors, 1));
        assertArrayEquals(new int[]{3, 0}, cursors);
        assertEquals(25f, track.sample(25, cursors, 0));
        assertEquals(0f, track.sample(0, cursors, 0));
        assertEquals(5f, track.sample(5, cursors, 1));
        assertArrayEquals(new int[]{0, 0}, cursors);
    }

    @Test void largeIntegerTimesDoNotCollapseNeighboringStepKeys() {
        long end = Long.MAX_VALUE;
        var clip = new ScalarKeyframeClip(new long[]{0, end - 2, end - 1, end}, new float[]{0, 1, 2, 3},
                new ScalarKeyframeClip.Mode[]{STEP, STEP, STEP},
                new EasingCurve[]{Easing.LINEAR, Easing.LINEAR, Easing.LINEAR}, null, null);
        var track = new ScalarKeyframe(clip, new PlaybackTiming(0, end, 1, NORMAL, BOTH));
        assertEquals(1f, track.sample(end - 2));
        assertEquals(2f, track.sample(end - 1));
        assertEquals(3f, track.sample(end));
        var reverse = new ScalarKeyframe(clip, new PlaybackTiming(0, end, 1, REVERSE, BOTH));
        assertEquals(3f, reverse.sample(0));
        assertEquals(2f, reverse.sample(1));
        assertEquals(1f, reverse.sample(2));
    }

    @Test void delayAlternateFillAndSingleKeyFollowPlaybackTiming() {
        var clip = new ScalarKeyframeClip(new long[]{0, 10}, new float[]{2, 12},
                new ScalarKeyframeClip.Mode[]{LINEAR}, new EasingCurve[]{Easing.LINEAR}, null, null);
        var track = new ScalarKeyframe(clip, new PlaybackTiming(5, 10, 2, ALTERNATE, NONE));
        assertTrue(Float.isNaN(track.sample(4)));
        assertEquals(2f, track.sample(5));
        assertEquals(12f, track.sample(15));
        assertEquals(7f, track.sample(20));
        assertTrue(Float.isNaN(track.sample(25)));
        assertEquals(2f, track.terminalValue());
        var single = new ScalarKeyframeClip(new long[]{0}, new float[]{9}, new ScalarKeyframeClip.Mode[0],
                new EasingCurve[0], null, null);
        var snap = new ScalarKeyframe(single, new PlaybackTiming(5, 0, 1, REVERSE, BOTH));
        assertEquals(9f, snap.sample(0));
        assertEquals(9f, snap.sample(5));
        assertEquals(9f, snap.terminalValue());
    }

    @Test void rejectsInvalidColumnsAndNonFiniteHermiteOutput() {
        var linear = new ScalarKeyframeClip.Mode[]{LINEAR};
        var easing = new EasingCurve[]{Easing.LINEAR};
        assertThrows(IllegalArgumentException.class, () -> new ScalarKeyframeClip(new long[]{0, 0},
                new float[]{0, 1}, linear, easing, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ScalarKeyframeClip(new long[]{0, 1},
                new float[]{0, Float.NaN}, linear, easing, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ScalarKeyframeClip(new long[]{0, 1},
                new float[]{0, 1}, new ScalarKeyframeClip.Mode[]{STEP}, new EasingCurve[]{Easing.IN_QUAD}, null, null));
        assertThrows(IllegalArgumentException.class, () -> new ScalarKeyframeClip(new long[]{0, 1},
                new float[]{0, 1}, new ScalarKeyframeClip.Mode[]{CUBIC_HERMITE}, easing, null, null));
        var huge = new ScalarKeyframeClip(new long[]{0, 100_000_000_000L}, new float[]{0, 1},
                new ScalarKeyframeClip.Mode[]{CUBIC_HERMITE}, easing,
                new float[]{0, 0}, new float[]{Float.MAX_VALUE, 0});
        assertThrows(IllegalArgumentException.class, () -> huge.sample(50_000_000_000L));
        assertThrows(IllegalArgumentException.class, () -> new ScalarKeyframe(huge,
                new PlaybackTiming(0, 1, 1, NORMAL, BOTH)));
    }
}
