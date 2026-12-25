/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.easing;

/** Built-in scalar easing curves over normalized progress. Enum ordinals are not protocol identifiers. */
public enum Easing implements EasingCurve {
    LINEAR(1),
    SMOOTHSTEP(2),
    SMOOTHERSTEP(3),
    IN_SINE(4),
    OUT_SINE(5),
    IN_OUT_SINE(6),
    IN_QUAD(7),
    OUT_QUAD(8),
    IN_OUT_QUAD(9),
    IN_CUBIC(10),
    OUT_CUBIC(11),
    IN_OUT_CUBIC(12),
    IN_QUART(13),
    OUT_QUART(14),
    IN_OUT_QUART(15),
    IN_QUINT(16),
    OUT_QUINT(17),
    IN_OUT_QUINT(18),
    IN_EXPO(19),
    OUT_EXPO(20),
    IN_OUT_EXPO(21),
    IN_CIRC(22),
    OUT_CIRC(23),
    IN_OUT_CIRC(24),
    IN_BACK(25),
    OUT_BACK(26),
    IN_OUT_BACK(27),
    OUT_BOUNCE(28),
    IN_BOUNCE(29),
    IN_OUT_BOUNCE(30),
    IN_ELASTIC(31),
    OUT_ELASTIC(32),
    IN_OUT_ELASTIC(33);

    private static final Easing[] BY_OPCODE = new Easing[34];

    static {
        for (Easing easing : values()) {
            if (BY_OPCODE[easing.opcode] != null) throw new ExceptionInInitializerError("Duplicate easing opcode");
            BY_OPCODE[easing.opcode] = easing;
        }
    }

    private final int opcode;

    Easing(int opcode) { this.opcode = opcode; }

    public int opcode() { return opcode; }

    /** Resolves a version-1 built-in opcode; unknown and reserved codes are rejected. */
    public static Easing fromOpcode(int opcode) {
        if (opcode <= 0 || opcode >= BY_OPCODE.length || BY_OPCODE[opcode] == null) {
            throw new IllegalArgumentException("Unknown built-in easing opcode: " + opcode);
        }
        return BY_OPCODE[opcode];
    }

    private static final float DEFAULT_BACK_OVERSHOOT = 1.70158f;

    /**
     * Samples finite progress, clamped to [0, 1]. The endpoints are exact;
     * overshooting curves may return values outside that interval.
     *
     * @throws IllegalArgumentException if progress is non-finite
     */
    @Override
    public float apply(float progress) {
        float t = EasingCurve.normalized(progress);
        if (t == 0f || t == 1f) return t;
        return switch (this) {
            case LINEAR -> t;
            case SMOOTHERSTEP -> smootherstep(t);
            case SMOOTHSTEP -> smoothstep(t);
            case IN_SINE -> easeInSine(t);
            case OUT_SINE -> easeOutSine(t);
            case IN_OUT_SINE -> easeInOutSine(t);
            case IN_QUAD -> easeInQuad(t);
            case OUT_QUAD -> easeOutQuad(t);
            case IN_OUT_QUAD -> easeInOutQuad(t);
            case IN_CUBIC -> easeInCubic(t);
            case OUT_CUBIC -> easeOutCubic(t);
            case IN_OUT_CUBIC -> easeInOutCubic(t);
            case IN_QUART -> easeInQuart(t);
            case OUT_QUART -> easeOutQuart(t);
            case IN_OUT_QUART -> easeInOutQuart(t);
            case IN_QUINT -> easeInQuint(t);
            case OUT_QUINT -> easeOutQuint(t);
            case IN_OUT_QUINT -> easeInOutQuint(t);
            case IN_EXPO -> easeInExpo(t);
            case OUT_EXPO -> easeOutExpo(t);
            case IN_OUT_EXPO -> easeInOutExpo(t);
            case IN_CIRC -> easeInCirc(t);
            case OUT_CIRC -> easeOutCirc(t);
            case IN_OUT_CIRC -> easeInOutCirc(t);
            case IN_BACK -> easeInBack(t, DEFAULT_BACK_OVERSHOOT);
            case OUT_BACK -> easeOutBack(t, DEFAULT_BACK_OVERSHOOT);
            case IN_OUT_BACK -> easeInOutBack(t, DEFAULT_BACK_OVERSHOOT);
            case OUT_BOUNCE -> easeOutBounce(t);
            case IN_BOUNCE -> easeInBounce(t);
            case IN_OUT_BOUNCE -> easeInOutBounce(t);
            case IN_ELASTIC -> EasingCurve.Elastic.IN_DEFAULT.apply(t);
            case OUT_ELASTIC -> EasingCurve.Elastic.OUT_DEFAULT.apply(t);
            case IN_OUT_ELASTIC -> EasingCurve.Elastic.IN_OUT_DEFAULT.apply(t);
        };
    }

    /** Samples clamped IEEE progress: infinities saturate, NaN propagates.
     *  Use finite {@link #apply(float)} for validated playback definitions. */
    public float applyClampedIeee(float progress) {
        return Float.isNaN(progress) ? progress : apply(Math.max(0f, Math.min(1f, progress)));
    }

    /** Samples a back curve with saturating progress and a nonnegative coefficient.
     *  NaN inputs or positive infinite overshoot produce NaN. */
    public float applyBackClampedIeee(float progress, float overshoot) {
        if (this != IN_BACK && this != OUT_BACK && this != IN_OUT_BACK) {
            throw new IllegalArgumentException("Not a back easing: " + this);
        }
        if (Float.isNaN(progress) || Float.isNaN(overshoot) || overshoot == Float.POSITIVE_INFINITY) {
            return Float.NaN;
        }
        return applyBack(Math.max(0f, Math.min(1f, progress)), Math.max(0f, overshoot));
    }

    /**
     * Samples a back curve with a finite, non-negative overshoot coefficient.
     * The coefficient is not a bound on the resulting displacement.
     *
     * @throws IllegalArgumentException for a non-back curve or invalid input
     */
    public float applyBack(float progress, float overshoot) {
        if (this != IN_BACK && this != OUT_BACK && this != IN_OUT_BACK) {
            throw new IllegalArgumentException("Not a back easing: " + this);
        }
        if (!Float.isFinite(overshoot) || overshoot < 0f) {
            throw new IllegalArgumentException("Invalid back overshoot");
        }
        float t = EasingCurve.normalized(progress);
        if (t == 0f || t == 1f) return t;
        // Large coefficients can overflow the legacy float intermediate (overshoot * 1.525).
        if (overshoot > Float.MAX_VALUE / 2f) return largeBack(t, overshoot);
        return switch (this) {
            case IN_BACK -> easeInBack(t, overshoot);
            case OUT_BACK -> easeOutBack(t, overshoot);
            case IN_OUT_BACK -> easeInOutBack(t, overshoot);
            default -> throw new AssertionError(this);
        };
    }

    private float largeBack(double t, double overshoot) {
        double value = switch (this) {
            case IN_BACK -> t * t * (t + overshoot * (t - 1.0));
            case OUT_BACK -> {
                double p = t - 1.0;
                yield 1.0 + p * p * (p + overshoot * (p + 1.0));
            }
            case IN_OUT_BACK -> {
                double p = t < 0.5 ? 2.0 * t : 2.0 * t - 2.0;
                double c = overshoot * 1.525;
                yield t < 0.5 ? p * p * (p + c * (p - 1.0)) * 0.5
                        : (p * p * (p + c * (p + 1.0)) + 2.0) * 0.5;
            }
            default -> throw new AssertionError(this);
        };
        return (float) value;
    }

    private static float smootherstep(double t) {
        return (float) (t * t * t * (t * (t * 6.0 - 15.0) + 10.0));
    }

    private static float smoothstep(float t) {
        return t * t * (3f - 2f * t);
    }

    private static float easeInSine(float t) {
        return 1f - (float) Math.cos(t * Math.PI * 0.5);
    }

    private static float easeOutSine(float t) {
        return (float) Math.sin(t * Math.PI * 0.5);
    }

    private static float easeInOutSine(float t) {
        return -((float) Math.cos(Math.PI * t) - 1f) * 0.5f;
    }

    private static float easeInQuad(float t) {
        return t * t;
    }

    private static float easeOutQuad(float t) {
        float p = 1f - t;
        return 1f - p * p;
    }

    private static float easeInOutQuad(float t) {
        if (t < 0.5f) return 2f * t * t;
        float p = -2f * t + 2f;
        return 1f - p * p * 0.5f;
    }

    private static float easeInCubic(float t) {
        return t * t * t;
    }

    private static float easeOutCubic(float t) {
        float p = 1f - t;
        return 1f - p * p * p;
    }

    private static float easeInOutCubic(float t) {
        if (t < 0.5f) return 4f * t * t * t;
        float p = -2f * t + 2f;
        return 1f - p * p * p * 0.5f;
    }

    private static float easeInQuart(float t) {
        float t2 = t * t;
        return t2 * t2;
    }

    private static float easeOutQuart(float t) {
        float p = 1f - t;
        float p2 = p * p;
        return 1f - p2 * p2;
    }

    private static float easeInOutQuart(float t) {
        if (t < 0.5f) {
            float t2 = t * t;
            return 8f * t2 * t2;
        }
        float p = -2f * t + 2f;
        float p2 = p * p;
        return 1f - p2 * p2 * 0.5f;
    }

    private static float easeInQuint(float t) {
        float t2 = t * t;
        return t2 * t2 * t;
    }

    private static float easeOutQuint(float t) {
        float p = 1f - t;
        float p2 = p * p;
        return 1f - p2 * p2 * p;
    }

    private static float easeInOutQuint(float t) {
        if (t < 0.5f) {
            float t2 = t * t;
            return 16f * t2 * t2 * t;
        }
        float p = -2f * t + 2f;
        float p2 = p * p;
        return 1f - p2 * p2 * p * 0.5f;
    }

    private static float easeInExpo(float t) {
        return t == 0f ? 0f : (float) Math.pow(2.0, 10.0 * t - 10.0);
    }

    private static float easeOutExpo(float t) {
        return t == 1f ? 1f : 1f - (float) Math.pow(2.0, -10.0 * t);
    }

    private static float easeInOutExpo(float t) {
        if (t == 0f) return 0f;
        if (t == 1f) return 1f;
        return t < 0.5f
                ? (float) Math.pow(2.0, 20.0 * t - 10.0) * 0.5f
                : (2f - (float) Math.pow(2.0, -20.0 * t + 10.0)) * 0.5f;
    }

    private static float easeInCirc(float t) {
        return 1f - (float) Math.sqrt(Math.max(0f, 1f - t * t));
    }

    private static float easeOutCirc(float t) {
        float p = t - 1f;
        return (float) Math.sqrt(Math.max(0f, 1f - p * p));
    }

    private static float easeInOutCirc(float t) {
        if (t < 0.5f) {
            float p = 2f * t;
            return (1f - (float) Math.sqrt(Math.max(0f, 1f - p * p))) * 0.5f;
        }
        float p = -2f * t + 2f;
        return ((float) Math.sqrt(Math.max(0f, 1f - p * p)) + 1f) * 0.5f;
    }

    private static float easeInBack(float t, float overshoot) {
        float c1 = overshoot;
        float c3 = c1 + 1f;
        return c3 * t * t * t - c1 * t * t;
    }

    private static float easeOutBack(float t, float overshoot) {
        float c1 = overshoot;
        float c3 = c1 + 1f;
        float p = t - 1f;
        return 1f + c3 * p * p * p + c1 * p * p;
    }

    private static float easeInOutBack(float t, float overshoot) {
        float c2 = overshoot * 1.525f;
        if (t < 0.5f) {
            float p = 2f * t;
            return p * p * ((c2 + 1f) * p - c2) * 0.5f;
        }
        float p = 2f * t - 2f;
        return (p * p * ((c2 + 1f) * p + c2) + 2f) * 0.5f;
    }

    private static float easeOutBounce(float t) {
        final float n1 = 7.5625f;
        final float d1 = 2.75f;

        if (t < 1f / d1) {
            return n1 * t * t;
        }
        if (t < 2f / d1) {
            float p = t - 1.5f / d1;
            return n1 * p * p + 0.75f;
        }
        if (t < 2.5f / d1) {
            float p = t - 2.25f / d1;
            return n1 * p * p + 0.9375f;
        }

        float p = t - 2.625f / d1;
        return n1 * p * p + 0.984375f;
    }

    private static float easeInBounce(float t) {
        return 1f - easeOutBounce(1f - t);
    }

    private static float easeInOutBounce(float t) {
        return t < 0.5f
                ? (1f - easeOutBounce(1f - 2f * t)) * 0.5f
                : (1f + easeOutBounce(2f * t - 1f)) * 0.5f;
    }
}
