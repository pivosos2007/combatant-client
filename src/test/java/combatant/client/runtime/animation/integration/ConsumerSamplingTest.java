/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.integration;

import combatant.client.features.gui.chat.VanillaChatMotion;
import combatant.client.features.gui.hud.nondraggable.impl.tab.TabListVisibility;
import combatant.client.render.effects.shockwave.RippleAnimation;
import combatant.client.runtime.animation.clock.FrameAnimationClock;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConsumerSamplingTest {
    @Test void chatMessageOffsetPreservesTimingAndConnectionReset() {
        var motion = new VanillaChatMotion();
        Object connection = new Object();
        motion.synchronize(connection);
        motion.arrived(1000L);
        assertEquals(0f, motion.messageOffset(999L, 10, false));
        assertEquals(8f, motion.messageOffset(1000L, 10, false));
        assertEquals(4f, motion.messageOffset(1075L, 10, false));
        assertEquals(0f, motion.messageOffset(1075L, 10, true));
        assertEquals(0f, motion.messageOffset(1150L, 10, false));
        motion.synchronize(connection);
        assertEquals(4f, motion.messageOffset(1075L, 10, false));
        motion.synchronize(new Object());
        assertEquals(0f, motion.messageOffset(1075L, 10, false));
    }

    @Test void chatInputOffsetRetainsBackOvershoot() {
        assertEquals(8, VanillaChatMotion.inputOffset(-1L));
        assertEquals(8, VanillaChatMotion.inputOffset(0L));
        assertEquals(-1, VanillaChatMotion.inputOffset(85L));
        assertEquals(0, VanillaChatMotion.inputOffset(170L));
        assertEquals(0, VanillaChatMotion.inputOffset(1000L));
    }

    @Test void tabVisibilityRetargetsFromCurrentSampleAndResetsOnDiscontinuity() {
        var visibility = new TabListVisibility();
        Object level = new Object();
        Object connection = new Object();
        assertEquals(0f, visibility.update(true, true, 1000L, level, connection));
        assertEquals(0.5f, visibility.update(true, true, 1110L, level, connection));
        assertEquals(0.5f, visibility.update(false, true, 1110L, level, connection));
        assertEquals(0f, visibility.update(false, true, 1195L, level, connection));
        assertEquals(1f, visibility.update(true, false, 1200L, level, connection));
        assertEquals(0f, visibility.update(true, true, 1800L, level, connection));
        assertEquals(0f, visibility.update(true, true, 1801L, level, new Object()));
        assertEquals(0f, visibility.update(true, true, 1802L, null, connection));
    }

    @Test void hudCoefficientSamplingRetainsSnapAndPausePolicy() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        long now = 1_000_000_000L;
        clock.publish(1000L, now);
        float actual = 100f;
        float expected = actual;
        float target = 40f;
        for (long interval : new long[]{16_000_000L, 8_000_000L, 32_000_000L,
                2_000_000_000L, 16_000_000L, 100_000_000L}) {
            now += interval;
            clock.publish(now / 1_000_000L, now);
            float dt = view.frameDeltaSeconds();
            if (interval == 2_000_000_000L) {
                assertEquals(1f / 60f, dt);
                assertEquals(interval, view.actualDeltaNanos());
            }
            expected += (target - expected) * Math.max(0f, Math.min(1f, dt * 12f));
            if (Math.abs(expected - target) <= 0.25f) expected = target;
            actual = ScalarInterpolation.snapWithinIeee(
                    ScalarInterpolation.stepByRateIeee(actual, target, dt, 12f), target, 0.25f);
            assertEquals(Float.floatToIntBits(expected), Float.floatToIntBits(actual));
        }
        assertEquals(target, actual);
    }

    @Test void hudBackOvershootRetainsPerConsumerParameter() {
        for (float overshoot : new float[]{1f, 1.12f, 1.25f}) {
            assertEquals(0f, Easing.OUT_BACK.applyBackClampedIeee(-1f, overshoot));
            assertEquals(1f, Easing.OUT_BACK.applyBackClampedIeee(2f, overshoot));
            assertTrue(Easing.OUT_BACK.applyBackClampedIeee(0.75f, overshoot) > 1f);
        }
        assertTrue(Easing.OUT_BACK.applyBackClampedIeee(0.75f, 1.25f)
                > Easing.OUT_BACK.applyBackClampedIeee(0.75f, 1f));
    }

    @Test void clickGuiCoefficientAndRateStepsRemainDistinct() {
        var clock = new FrameAnimationClock();
        clock.publish(1000L, 1_000_000_000L);
        clock.publish(1020L, 1_020_000_000L);
        float dt = clock.view().frameDeltaSeconds();
        assertEquals(0.02f, dt);
        assertEquals(0.2f, ScalarInterpolation.lerpClampedNativePrecision(0f, 1f, 0.2f));
        assertEquals(dt * 0.2f, ScalarInterpolation.stepByRateIeee(0f, 1f, dt, 0.2f));
        assertEquals(1f, ScalarInterpolation.stepByRateIeee(0f, 1f, dt, 100f));
    }

    @Test void clickGuiRangeClampPreservesLegacyIeeeSemantics() {
        assertEquals(1f, ScalarInterpolation.clampIeee(0.5f, 1f, 2f));
        assertEquals(2f, ScalarInterpolation.clampIeee(4f, 1f, 2f));
        assertEquals(1.5f, ScalarInterpolation.clampIeee(1.5f, 1f, 2f));
        assertEquals(0f, ScalarInterpolation.clampIeee(12f, 0f, 0f));
        assertEquals(2f, ScalarInterpolation.clampIeee(1f, 2f, 0f));
        assertTrue(Float.isNaN(ScalarInterpolation.clampIeee(Float.NaN, 0f, 1f)));
        assertEquals(1.0, ScalarInterpolation.clampIeee(Double.POSITIVE_INFINITY, -1.0, 1.0));
        assertEquals(-1.0, ScalarInterpolation.clampIeee(Double.NEGATIVE_INFINITY, -1.0, 1.0));
    }

    @Test void clickGuiCaretUsesPublishedFramePhaseRatherThanWallTime() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        var source = FrameAnimationClock.VisualSource.FRAME;
        clock.publish(600L, 1_000_000_000L);
        assertTrue(view.blink(500L, source));
        for (int i = 1; i <= 5; i++) {
            clock.publish(600L + i * 100L, 1_000_000_000L + i * 100_000_000L);
        }
        assertFalse(view.blink(500L, source));
        assertTrue(view.blink(500L, FrameAnimationClock.VisualSource.WALL));
        double phase = view.visualTimelineMillis(source);
        assertEquals(phase, view.visualTimelineMillis(source));
        for (int i = 6; i <= 10; i++) {
            clock.publish(600L + i * 100L, 1_000_000_000L + i * 100_000_000L);
        }
        assertTrue(view.blink(500L, source));
    }

    @Test void xaeroMotionDeltaBoundsRemainIndependentOfActualClock() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1000L, 1_000_000_000L);
        clock.publish(1001L, 1_001_000_000L);
        float fast = Math.min(1f / 30f, Math.max(1f / 240f, view.frameDeltaSeconds()));
        assertEquals(1f / 240f, fast);
        // The visual bound must not modify the measured clock interval.
        clock.publish(1051L, 1_051_000_000L);
        float slow = Math.min(1f / 30f, Math.max(1f / 240f, view.frameDeltaSeconds()));
        assertEquals(1f / 30f, slow);
        assertEquals(50_000_000L, view.actualDeltaNanos());
    }

    @Test void menuPhaseSourcesRemainDistinctAcrossWallClockCorrection() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1000L, 10_000_000_000L);
        clock.publish(1020L, 10_020_000_000L);
        assertEquals(1020.0, view.visualTimelineMillis(FrameAnimationClock.VisualSource.WALL));
        assertEquals(10020.0, view.visualTimelineMillis(FrameAnimationClock.VisualSource.MONOTONIC));
        double previousFrame = view.visualTimelineMillis(FrameAnimationClock.VisualSource.FRAME);
        clock.publish(900L, 10_040_000_000L);
        assertEquals(900.0, view.visualTimelineMillis(FrameAnimationClock.VisualSource.WALL));
        assertEquals(10040.0, view.visualTimelineMillis(FrameAnimationClock.VisualSource.MONOTONIC));
        assertTrue(view.visualTimelineMillis(FrameAnimationClock.VisualSource.FRAME) > previousFrame);
        assertEquals(1f / 60f, view.visualDeltaSeconds(FrameAnimationClock.VisualSource.WALL));
        assertEquals(20_000_000L, view.actualDeltaNanos());
        assertEquals((float) (900.0 * 0.006f), view.phase(0.006f, FrameAnimationClock.VisualSource.WALL));
        assertEquals((float) (10040.0 * 0.0045f), view.phase(0.0045f, FrameAnimationClock.VisualSource.MONOTONIC));
    }

    @Test void compatibilityMinimumStepDoesNotChangeMeasuredTime() {
        var clock = new FrameAnimationClock();
        var view = clock.view();
        clock.publish(1000L, 1_000_000_000L);
        clock.publish(1000L, 1_000_500_000L);
        float dt = Math.max(0.001f, view.frameDeltaSeconds());
        assertEquals(0.001f, dt);
        assertEquals(500_000L, view.actualDeltaNanos());
        assertEquals(0.001f * 13f,
                ScalarInterpolation.stepByRateIeee(0f, 1f, dt, 13f));
        assertEquals(0.001f * 9.5f,
                ScalarInterpolation.stepByRateIeee(0f, 1f, dt, 9.5f));
    }

    @Test void rippleSharedCurvesPreserveLegacyShapeWithinFloatTolerance() {
        for (int i = 0; i <= 4096; i++) {
            float t = i / 4096f;
            float q = t - 1f;
            float back = t == 0f || t == 1f ? t
                    : 1f + q * q * (2.70158f * q + 1.70158f);
            float elastic = t == 0f || t == 1f ? t
                    : (float) (1.0 + Math.pow(2.0, -10.0 * t)
                    * Math.sin((10.0 * t - 0.75) * (2.0 * Math.PI / 3.0)));
            assertEquals(t, RippleAnimation.radius(t, RippleAnimation.Easing.LINEAR));
            assertEquals(back, RippleAnimation.radius(t, RippleAnimation.Easing.BACK_OUT), 1e-6f);
            assertEquals(elastic, RippleAnimation.radius(t, RippleAnimation.Easing.ELASTIC), 1e-6f);
            float rise = Math.clamp(t / 0.18f, 0f, 1f);
            float envelope = rise * rise * (3f - 2f * rise)
                    * Math.clamp((1f - t) / 0.30f, 0f, 1f);
            assertEquals(envelope, RippleAnimation.envelope(t), 1e-6f);
        }
    }

    @Test void rippleSaturatesProgressAndRetainsIeeeAbsence() {
        for (var easing : RippleAnimation.Easing.values()) {
            assertEquals(0f, RippleAnimation.radius(Float.NEGATIVE_INFINITY, easing));
            assertEquals(1f, RippleAnimation.radius(Float.POSITIVE_INFINITY, easing));
            assertTrue(Float.isNaN(RippleAnimation.radius(Float.NaN, easing)));
        }
        assertEquals(0f, RippleAnimation.envelope(-1f));
        assertEquals(0f, RippleAnimation.envelope(2f));
        assertTrue(Float.isNaN(RippleAnimation.envelope(Float.NaN)));
    }
}
