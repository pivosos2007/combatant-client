/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.Reason;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Objects;

public class NumberValue<N extends Number> extends ConfigValue<N> {

    private final N min, max;

    public NumberValue(String name, N def, N min, N max) {
        super(name, def);
        this.min = Objects.requireNonNull(min);
        this.max = Objects.requireNonNull(max);
        Objects.requireNonNull(def);
        if (def.getClass() != min.getClass() || def.getClass() != max.getClass()
                || compare(min, max) > 0) throw new IllegalArgumentException("Invalid numeric range: " + name);
        this.value = bounded(def);
    }

    public N getMin() { return min; }
    public N getMax() { return max; }

    private static BigDecimal decimal(Number number) {
        return new BigDecimal(number.toString());
    }

    private static int compare(Number a, Number b) {
        if (a instanceof Long && b instanceof Long) return Long.compare(a.longValue(), b.longValue());
        if (a instanceof Integer && b instanceof Integer) return Integer.compare(a.intValue(), b.intValue());
        if (!Double.isFinite(a.doubleValue()) || !Double.isFinite(b.doubleValue()))
            throw new IllegalArgumentException("Non-finite numeric value");
        return Double.compare(a.doubleValue(), b.doubleValue());
    }

    private N bounded(N candidate) {
        Objects.requireNonNull(candidate, getName());
        if (candidate.getClass() != min.getClass()) throw new IllegalArgumentException("Wrong numeric type: " + getName());
        if (compare(candidate, min) < 0) return min;
        if (compare(candidate, max) > 0) return max;
        return candidate;
    }

    @Override protected N normalizeValue(N candidate) { return bounded(candidate); }

    @SuppressWarnings("unchecked")
    private N decode(Number number) {
        if (min instanceof Integer || min instanceof Long) {
            if (!(number instanceof Integer || number instanceof Long || number instanceof Short
                    || number instanceof Byte || number instanceof BigInteger || number instanceof BigDecimal)) {
                if (!Double.isFinite(number.doubleValue())) {
                    throw new IllegalArgumentException("Non-finite numeric value");
                }
            }
            BigDecimal clamped = decimal(number).max(decimal(min)).min(decimal(max));
            if (min instanceof Integer) return (N) Integer.valueOf(clamped.intValue());
            return (N) Long.valueOf(clamped.longValue());
        }
        double raw = number.doubleValue();
        if (!Double.isFinite(raw)) throw new IllegalArgumentException("Non-finite numeric value");
        double v = Math.max(min.doubleValue(), Math.min(max.doubleValue(), raw));
        if (min instanceof Float) return (N) Float.valueOf((float) v);
        if (min instanceof Double) return (N) Double.valueOf(v);
        throw new IllegalArgumentException("Unsupported numeric type: " + min.getClass());
    }

    public N castToType(double v) { return decode(v); }

    @Override public Object toJson() { return value; }

    @Override public LoadResult fromJson(Object json) {
        if (!(json instanceof Number number)) return LoadResult.ignored();
        final N decoded;
        try { decoded = decode(number); }
        catch (IllegalArgumentException ex) {
            return LoadResult.invalid(Reason.of("value.invalid", getName(), String.valueOf(ex.getMessage())));
        }
        return applyLoaded(decoded);
    }

    @Override
    public String toDisplay() {
        if (value instanceof Float || value instanceof Double) {
            return new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT))
                    .format(value.doubleValue());
        }
        return super.toDisplay();
    }
}
