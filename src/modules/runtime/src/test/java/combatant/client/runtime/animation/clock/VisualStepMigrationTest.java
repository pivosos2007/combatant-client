/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VisualStepMigrationTest {
    @Test void dynamicIslandVisualStepMatchesPreviousCoefficientOnFixedSchedules() {
        for (int fps : new int[]{30, 60, 144}) {
            var clock = new FrameAnimationClock();
            long nanos = 1_000_000_000L;
            long period = 1_000_000_000L / fps;
            clock.publish(1000L, nanos);
            float oldValue = 0f, newValue = 0f;
            float oldWidth = 100f, newWidth = 100f;
            for (int frame = 0; frame < 180; frame++) {
                long interval = frame == 90 ? 800_000_000L : period;
                nanos += interval;
                clock.publish(nanos / 1_000_000L, nanos);
                float oldDelta = frame == 90 ? 1f / 60f : (float) (interval / 1_000_000_000.0);
                float newDelta = clock.view().frameDeltaSeconds();
                assertEquals(Float.floatToIntBits(oldDelta), Float.floatToIntBits(newDelta));
                float target = frame < 60 || frame >= 120 ? 1f : 0f;
                oldValue = legacyStep(oldValue, target, oldDelta, 10f, 0.002f);
                newValue = ScalarInterpolation.snapWithinIeee(
                        ScalarInterpolation.stepByRateIeee(newValue, target, newDelta, 10f), target, 0.002f);
                assertEquals(Float.floatToIntBits(oldValue), Float.floatToIntBits(newValue));
                float oldTargetWidth = 100f + (300f - 100f) * oldValue;
                float newTargetWidth = ScalarInterpolation.lerpClampedNativePrecision(100f, 300f, newValue);
                oldWidth = legacyStep(oldWidth, oldTargetWidth, oldDelta, 12f, 0.05f);
                newWidth = ScalarInterpolation.snapWithinIeee(
                        ScalarInterpolation.stepByRateIeee(newWidth, newTargetWidth, newDelta, 12f), newTargetWidth, 0.05f);
                assertEquals(Float.floatToIntBits(oldWidth), Float.floatToIntBits(newWidth));
                float p = 1f - oldValue;
                assertEquals(Float.floatToIntBits(1f - p * p * p),
                        Float.floatToIntBits(Easing.OUT_CUBIC.applyClampedIeee(newValue)));
            }
        }
    }

    private static float legacyStep(float value, float target, float delta, float rate, float epsilon) {
        float t = Math.max(0f, Math.min(1f, delta * rate));
        float next = value + (target - value) * t;
        return Math.abs(next - target) <= Math.max(0f, epsilon) ? target : next;
    }
}
