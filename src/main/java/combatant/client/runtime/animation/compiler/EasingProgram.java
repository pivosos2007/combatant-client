/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.compiler;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Objects;

/**
 * Immutable table of resolved easing definitions. Indices are local to a program;
 * playback must retain that program for the lifetime of its indices. Compilation
 * and decoding are cold paths; sampling performs neither decoding nor map lookup.
 */
public final class EasingProgram {
    public static final int VERSION = 1;
    public static final int MAX_DEFINITIONS = 65_536;
    public static final int MAX_WORDS = 1_048_576;
    public static final int BACK = 0x100;
    public static final int ELASTIC = 0x101;
    public static final int CUBIC_BEZIER = 0x102;
    public static final int STEPS = 0x103;
    public static final int SAMPLED = 0x104;

    private final EasingCurve[] curves;
    private final int wordCount;

    private EasingProgram(EasingCurve[] curves, int wordCount) {
        this.curves = curves;
        this.wordCount = wordCount;
    }

    public int size() { return curves.length; }
    public EasingCurve curve(int index) { return curves[index]; }
    public float sample(int index, float progress) { return curves[index].apply(progress); }

    /** Cold-path interning; returned indices remain valid across subsequent additions. */
    public static final class Builder {
        private final ArrayList<EasingCurve> curves = new ArrayList<>();
        private final HashMap<EasingCurve, Integer> indices = new HashMap<>();
        private int wordCount = 2;

        public int intern(EasingCurve curve) {
            Objects.requireNonNull(curve, "curve");
            Integer existing = indices.get(curve);
            if (existing != null) return existing;
            int words = 2 + payloadWords(curve);
            if (curves.size() >= MAX_DEFINITIONS || words > MAX_WORDS - wordCount) {
                throw new IllegalArgumentException("Easing program capacity exceeded");
            }
            int index = curves.size();
            curves.add(curve);
            indices.put(curve, index);
            wordCount += words;
            return index;
        }

        public EasingProgram build() {
            return new EasingProgram(curves.toArray(EasingCurve[]::new), wordCount);
        }
    }

    /**
     * Detached word encoding: version, definition count, then repeated
     * opcode/payload-word-count/payload. Floats occupy one IEEE-754 binary32 word.
     * This specifies words, not byte order or a V8 packet format.
     */
    public int[] encode() {
        int[] words = new int[wordCount];
        words[0] = VERSION;
        words[1] = curves.length;
        int offset = 2;
        for (EasingCurve curve : curves) {
            int length = payloadWords(curve);
            words[offset + 1] = length;
            int p = offset + 2;
            switch (curve) {
                case Easing builtin -> words[offset] = builtin.opcode();
                case EasingCurve.Back back -> {
                    words[offset] = BACK;
                    words[p] = back.variant().opcode();
                    words[p + 1] = bits(back.overshoot());
                }
                case EasingCurve.Elastic elastic -> {
                    words[offset] = ELASTIC;
                    words[p] = directionId(elastic.direction());
                    words[p + 1] = bits(elastic.amplitude());
                    words[p + 2] = bits(elastic.period());
                }
                case EasingCurve.CubicBezier bezier -> {
                    words[offset] = CUBIC_BEZIER;
                    words[p] = bits(bezier.x1());
                    words[p + 1] = bits(bezier.y1());
                    words[p + 2] = bits(bezier.x2());
                    words[p + 3] = bits(bezier.y2());
                }
                case EasingCurve.Steps steps -> {
                    words[offset] = STEPS;
                    words[p] = steps.count();
                    words[p + 1] = stepId(steps.position());
                }
                case EasingCurve.Sampled sampled -> {
                    words[offset] = SAMPLED;
                    float[] samples = sampled.copySamples();
                    for (int i = 0; i < samples.length; i++) words[p + i] = bits(samples[i]);
                }
            }
            offset = p + length;
        }
        return words;
    }

    /**
     * Resolves a complete version-1 word stream. All records must be valid before
     * a program is published. The caller must not mutate the input during decoding;
     * the returned program retains no reference to it. Indices and duplicate records
     * are preserved. Unknown versions/opcodes, trailing words and invalid parameters fail.
     */
    public static EasingProgram decode(int[] words) {
        Objects.requireNonNull(words, "words");
        if (words.length < 2 || words.length > MAX_WORDS || words[0] != VERSION) {
            throw new IllegalArgumentException("Invalid easing program header");
        }
        int count = words[1];
        if (count < 0 || count > MAX_DEFINITIONS || count > (words.length - 2) / 2) {
            throw new IllegalArgumentException("Invalid easing definition count");
        }
        EasingCurve[] curves = new EasingCurve[count];
        int offset = 2;
        for (int i = 0; i < count; i++) {
            if (words.length - offset < 2) throw new IllegalArgumentException("Truncated easing record");
            int opcode = words[offset];
            int length = words[offset + 1];
            int p = offset + 2;
            if (length < 0 || length > words.length - p) {
                throw new IllegalArgumentException("Invalid easing payload length");
            }
            curves[i] = decodeCurve(opcode, words, p, length);
            offset = p + length;
        }
        if (offset != words.length) throw new IllegalArgumentException("Trailing easing program words");
        return new EasingProgram(curves, words.length);
    }

    private static EasingCurve decodeCurve(int opcode, int[] words, int p, int length) {
        return switch (opcode) {
            case BACK -> {
                requireLength(length, 2);
                yield new EasingCurve.Back(Easing.fromOpcode(words[p]), value(words[p + 1]));
            }
            case ELASTIC -> {
                requireLength(length, 3);
                yield new EasingCurve.Elastic(direction(words[p]), value(words[p + 1]), value(words[p + 2]));
            }
            case CUBIC_BEZIER -> {
                requireLength(length, 4);
                yield new EasingCurve.CubicBezier(value(words[p]), value(words[p + 1]),
                        value(words[p + 2]), value(words[p + 3]));
            }
            case STEPS -> {
                requireLength(length, 2);
                yield new EasingCurve.Steps(words[p], stepPosition(words[p + 1]));
            }
            case SAMPLED -> {
                if (length < 2 || length > EasingCurve.Sampled.MAX_SAMPLES) {
                    throw new IllegalArgumentException("Invalid easing sample count");
                }
                float[] samples = new float[length];
                for (int i = 0; i < length; i++) samples[i] = value(words[p + i]);
                yield new EasingCurve.Sampled(samples);
            }
            default -> {
                requireLength(length, 0);
                yield Easing.fromOpcode(opcode);
            }
        };
    }

    private static int payloadWords(EasingCurve curve) {
        return switch (curve) {
            case Easing ignored -> 0;
            case EasingCurve.Back ignored -> 2;
            case EasingCurve.Elastic ignored -> 3;
            case EasingCurve.CubicBezier ignored -> 4;
            case EasingCurve.Steps ignored -> 2;
            case EasingCurve.Sampled sampled -> sampled.size();
        };
    }

    private static void requireLength(int actual, int expected) {
        if (actual != expected) throw new IllegalArgumentException("Unexpected easing payload length");
    }

    private static int bits(float value) { return Float.floatToRawIntBits(value); }
    private static float value(int bits) { return Float.intBitsToFloat(bits); }

    private static int directionId(EasingCurve.Direction direction) {
        return switch (direction) { case IN -> 1; case OUT -> 2; case IN_OUT -> 3; };
    }

    private static EasingCurve.Direction direction(int id) {
        return switch (id) {
            case 1 -> EasingCurve.Direction.IN;
            case 2 -> EasingCurve.Direction.OUT;
            case 3 -> EasingCurve.Direction.IN_OUT;
            default -> throw new IllegalArgumentException("Unknown elastic direction: " + id);
        };
    }

    private static int stepId(EasingCurve.StepPosition position) {
        return switch (position) {
            case JUMP_START -> 1;
            case JUMP_END -> 2;
            case JUMP_NONE -> 3;
            case JUMP_BOTH -> 4;
        };
    }

    private static EasingCurve.StepPosition stepPosition(int id) {
        return switch (id) {
            case 1 -> EasingCurve.StepPosition.JUMP_START;
            case 2 -> EasingCurve.StepPosition.JUMP_END;
            case 3 -> EasingCurve.StepPosition.JUMP_NONE;
            case 4 -> EasingCurve.StepPosition.JUMP_BOTH;
            default -> throw new IllegalArgumentException("Unknown step position: " + id);
        };
    }
}
