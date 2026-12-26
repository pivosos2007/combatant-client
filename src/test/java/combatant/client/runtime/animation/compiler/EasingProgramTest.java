/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.compiler;

import combatant.client.runtime.animation.AnimationValueType;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class EasingProgramTest {
    @Test void versionOneIdsRemainStable() {
        String[] easingNames = ("LINEAR SMOOTHSTEP SMOOTHERSTEP IN_SINE OUT_SINE IN_OUT_SINE "
                + "IN_QUAD OUT_QUAD IN_OUT_QUAD IN_CUBIC OUT_CUBIC IN_OUT_CUBIC "
                + "IN_QUART OUT_QUART IN_OUT_QUART IN_QUINT OUT_QUINT IN_OUT_QUINT "
                + "IN_EXPO OUT_EXPO IN_OUT_EXPO IN_CIRC OUT_CIRC IN_OUT_CIRC "
                + "IN_BACK OUT_BACK IN_OUT_BACK OUT_BOUNCE IN_BOUNCE IN_OUT_BOUNCE "
                + "IN_ELASTIC OUT_ELASTIC IN_OUT_ELASTIC").split(" ");
        for (int i = 0; i < easingNames.length; i++) {
            Easing easing = Easing.valueOf(easingNames[i]);
            assertEquals(i + 1, easing.opcode());
            assertSame(easing, Easing.fromOpcode(i + 1));
        }
        String[] types = {"FLOAT", "DOUBLE", "VECTOR2", "VECTOR3", "VECTOR4", "ANGLE_RADIANS", "ARGB8", "QUATERNION"};
        for (int i = 0; i < types.length; i++) {
            AnimationValueType type = AnimationValueType.valueOf(types[i]);
            assertEquals(i + 1, type.id());
            assertSame(type, AnimationValueType.fromId(i + 1));
        }
        assertThrows(IllegalArgumentException.class, () -> Easing.fromOpcode(0));
        assertThrows(IllegalArgumentException.class, () -> Easing.fromOpcode(EasingProgram.BACK));
        assertThrows(IllegalArgumentException.class, () -> AnimationValueType.fromId(-1));
        assertThrows(IllegalArgumentException.class, () -> AnimationValueType.fromId(9));
    }

    @Test void compilerInternsAndDetachesWithoutChangingPriorIndices() {
        var builder = new EasingProgram.Builder();
        assertEquals(0, builder.intern(Easing.LINEAR));
        assertEquals(1, builder.intern(new EasingCurve.Sampled(new float[]{0f, 0.4f, 1f})));
        assertEquals(1, builder.intern(new EasingCurve.Sampled(new float[]{0f, 0.4f, 1f})));
        var first = builder.build();
        assertEquals(2, builder.intern(Easing.IN_CUBIC));
        assertEquals(2, first.size());
        assertEquals(3, builder.build().size());
        assertEquals(0.4f, first.sample(1, 0.5f));
        int[] words = first.encode();
        assertArrayEquals(new int[]{1, 2, 1, 0, 0x104, 3, 0, Float.floatToRawIntBits(0.4f),
                Float.floatToRawIntBits(1f)}, words);
        var decoded = EasingProgram.decode(words);
        Arrays.fill(words, -1);
        assertEquals(0.4f, decoded.sample(1, 0.5f));
        assertArrayEquals(first.encode(), decoded.encode());
        assertThrows(IndexOutOfBoundsException.class, () -> first.sample(2, 0.5f));
    }

    @Test void allCurveFamiliesRoundTripAndSampleIdentically() {
        var builder = new EasingProgram.Builder();
        for (Easing easing : Easing.values()) builder.intern(easing);
        for (var direction : EasingCurve.Direction.values()) {
            builder.intern(new EasingCurve.Elastic(direction, 2f, 0.7f));
        }
        for (var position : EasingCurve.StepPosition.values()) {
            builder.intern(new EasingCurve.Steps(5, position));
        }
        builder.intern(new EasingCurve.Back(Easing.IN_OUT_BACK, 3f));
        builder.intern(new EasingCurve.CubicBezier(1f, -2f, 0f, 3f));
        builder.intern(new EasingCurve.Sampled(new float[]{0f, -3f, 2f, 1f}));
        var original = builder.build();
        var restored = EasingProgram.decode(original.encode());
        assertArrayEquals(original.encode(), restored.encode());
        for (int i = 0; i < original.size(); i++) {
            assertEquals(original.curve(i), restored.curve(i));
            for (int t = -1; t <= 129; t++) {
                assertEquals(original.sample(i, t / 128f), restored.sample(i, t / 128f));
            }
        }
    }

    @Test void decodeRejectsMalformedStreamsAndInvalidParameters() {
        int one = Float.floatToRawIntBits(1f);
        int nan = Float.floatToRawIntBits(Float.NaN);
        int[][] invalid = {
                {}, {1}, {2, 0}, {1, -1}, {1, Integer.MAX_VALUE}, {1, 0, 1},
                {1, 1, 1}, {1, 1, 1, -1}, {1, 1, 1, Integer.MAX_VALUE}, {1, 1, 1, 1, 0},
                {1, 1, 255, 0}, {1, 1, 0x100, 2, 1, one}, {1, 1, 0x100, 2, 25, nan},
                {1, 1, 0x101, 3, 4, one, one}, {1, 1, 0x102, 3, 0, 0, one},
                {1, 1, 0x103, 2, 1, 3}, {1, 1, 0x103, 2, 2, 5},
                {1, 1, 0x104, 1, 0}, {1, 1, 0x104, 3, 0, nan, one}, {1, 1, 0x104, 2, one, one}
        };
        for (int[] words : invalid) {
            assertThrows(IllegalArgumentException.class, () -> EasingProgram.decode(words), Arrays.toString(words));
        }
        assertThrows(IllegalArgumentException.class, () -> EasingProgram.decode(new int[EasingProgram.MAX_WORDS + 1]));
        assertEquals(0, EasingProgram.decode(new int[]{1, 0}).size());
        var duplicates = EasingProgram.decode(new int[]{1, 2, 1, 0, 1, 0});
        assertEquals(2, duplicates.size());
        assertArrayEquals(new int[]{1, 2, 1, 0, 1, 0}, duplicates.encode());
    }

    @Test void compilerEnforcesWordBudgetBeforePublishingAnIndex() {
        var builder = new EasingProgram.Builder();
        float[] samples = new float[EasingCurve.Sampled.MAX_SAMPLES];
        samples[samples.length - 1] = 1f;
        int count = (EasingProgram.MAX_WORDS - 2) / (samples.length + 2);
        for (int i = 0; i < count; i++) {
            samples[1] = i;
            assertEquals(i, builder.intern(new EasingCurve.Sampled(samples)));
        }
        samples[1] = count;
        assertThrows(IllegalArgumentException.class, () -> builder.intern(new EasingCurve.Sampled(samples)));
        assertEquals(count, builder.build().size());
        assertEquals(count, builder.intern(Easing.LINEAR));
        assertEquals(count + 1, builder.build().size());
    }
}
