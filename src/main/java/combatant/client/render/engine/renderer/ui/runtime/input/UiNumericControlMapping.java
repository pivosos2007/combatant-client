/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/** Immutable range mapping; never retains or writes a model. Quantization is presentation policy,
 * anchored at the minimum with half-up ties toward the maximum. Exact endpoints are always reachable. */
public final class UiNumericControlMapping<N extends Number> {
    private final N min, max;
    private final BigDecimal lower, upper, span, step;
    private final boolean integral;

    public UiNumericControlMapping(N min, N max, BigDecimal step) {
        this.min = Objects.requireNonNull(min);
        this.max = Objects.requireNonNull(max);
        if (min.getClass() != max.getClass() || !supported(min) || !supported(max)) {
            throw new IllegalArgumentException("Unsupported numeric control range");
        }
        integral = min instanceof Integer || min instanceof Long;
        lower = decimal(min); upper = decimal(max); span = upper.subtract(lower);
        if (span.signum() < 0 || !integral && Double.compare(min.doubleValue(), max.doubleValue()) > 0) {
            throw new IllegalArgumentException("Reversed numeric control range");
        }
        // Bounded decimal policy prevents enormous allocations from pathological exponents.
        if (step != null && (step.signum() <= 0 || step.precision() > 64 || Math.abs((long) step.scale()) > 400
                || integral && step.stripTrailingZeros().scale() > 0)) {
            throw new IllegalArgumentException("Invalid numeric control step");
        }
        this.step = integral && step == null ? BigDecimal.ONE : step;
    }

    public static <N extends Number> UiNumericControlMapping<N> of(NumberValue<N> model, BigDecimal step) {
        Objects.requireNonNull(model);
        return new UiNumericControlMapping<>(model.getMin(), model.getMax(), step);
    }

    private static boolean supported(Number value) {
        return value instanceof Integer || value instanceof Long
                || value instanceof Float f && Float.isFinite(f)
                || value instanceof Double d && Double.isFinite(d);
    }

    private static BigDecimal decimal(Number value) { return new BigDecimal(value.toString()); }

    /** Inverse mapping for display; invalid/wrong-type input is not a valid coordinate. */
    public double fraction(N value) {
        if (value == null || value.getClass() != min.getClass() || !supported(value)) return Double.NaN;
        if (span.signum() == 0) return 0;
        return UiControlCoordinates.clamp(decimal(value).subtract(lower).divide(span, MathContext.DECIMAL128).doubleValue());
    }

    /** Exact wire type; finite out-of-range fractions clamp, nonfinite input is rejected. */
    public UiSettingEditCommand.Value operand(double fraction) {
        double unit = UiControlCoordinates.clamp(fraction);
        if (!Double.isFinite(unit)) return null;
        if (unit == 0) return encode(min);
        if (unit == 1) return encode(max);
        if (span.signum() == 0) return encode(min);
        // Continuous floating-point path avoids per-event BigDecimal allocation. A convex
        // combination avoids overflowing max-min for ranges crossing zero.
        if (step == null) {
            double a = min.doubleValue(), b = max.doubleValue();
            double v = a <= 0 && b >= 0 ? a * (1 - unit) + b * unit : Math.fma(b - a, unit, a);
            v = Math.max(a, Math.min(b, v));
            return min instanceof Float ? new UiSettingEditCommand.Float32((float) v) : new UiSettingEditCommand.Float64(v);
        }
        // No conversion of integer limits to double: even the full signed long span is exact.
        BigDecimal offset = span.multiply(BigDecimal.valueOf(unit));
        BigDecimal snapped = offset.divide(step, 0, RoundingMode.HALF_UP).multiply(step);
        BigDecimal v = lower.add(snapped).max(lower).min(upper);
        if (min instanceof Integer) return new UiSettingEditCommand.Int32(v.intValueExact());
        if (min instanceof Long) return new UiSettingEditCommand.Int64(v.longValueExact());
        if (min instanceof Float) return new UiSettingEditCommand.Float32(v.floatValue());
        return new UiSettingEditCommand.Float64(v.doubleValue());
    }

    private static UiSettingEditCommand.Value encode(Number value) {
        return switch (value) {
            case Integer i -> new UiSettingEditCommand.Int32(i);
            case Long l -> new UiSettingEditCommand.Int64(l);
            case Float f -> new UiSettingEditCommand.Float32(f);
            case Double d -> new UiSettingEditCommand.Float64(d);
            default -> throw new IllegalArgumentException("Unsupported numeric type");
        };
    }

    /** Uses current logical bounds so a relayout never changes the coordinate space of a drag. */
    public UiControlledDrag.Proposal<N> proposal(UiControlCoordinates.Axis axis, boolean reverse) {
        Objects.requireNonNull(axis);
        return (initial, frame) -> initial.committed().getClass() == min.getClass()
                ? operand(UiControlCoordinates.fraction(frame.bounds(), axis, reverse, frame.x(), frame.y())) : null;
    }
}
