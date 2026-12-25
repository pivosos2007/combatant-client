/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.Objects;

/** Preferred flex main-axis border-box size, before grow/shrink and excluding margins. */
public record UiFlexBasis(Kind kind, float value) {
    public enum Kind { AUTO, LOGICAL, FRACTION }
    public static final UiFlexBasis AUTO = new UiFlexBasis(Kind.AUTO, 0.0f);

    public UiFlexBasis {
        Objects.requireNonNull(kind);
        if (!Float.isFinite(value) || value < 0.0f || (kind == Kind.AUTO && value != 0.0f)) {
            throw new IllegalArgumentException("Invalid flex basis");
        }
        if (value == 0.0f) value = 0.0f;
    }

    public static UiFlexBasis logical(float units) { return new UiFlexBasis(Kind.LOGICAL, units); }

    /** 1 represents 100% of the parent's definite inner viewport, before subtracting margins or gaps. */
    public static UiFlexBasis fraction(float fraction) { return new UiFlexBasis(Kind.FRACTION, fraction); }

    /** Parses the sparse inline value; null means that no basis override was authored. */
    static UiFlexBasis parseInline(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            if (value >= 0.0 && Double.isFinite(value) && Float.isFinite((float) value)) {
                return logical((float) value);
            }
        } else if (raw instanceof String text) {
            if (text.equals("auto")) return AUTO;
            if (unsignedPercentage(text)) {
                double value = Double.parseDouble(text.substring(0, text.length() - 1)) / 100.0;
                if (Double.isFinite(value) && Float.isFinite((float) value)) return fraction((float) value);
            }
        }
        throw new IllegalArgumentException("UI inline style 'flexBasis' must be auto, a finite nonnegative number, or an unsigned decimal percentage.");
    }

    private static boolean unsignedPercentage(String value) {
        int end = value.length() - 1;
        if (end < 1 || value.charAt(end) != '%') return false;
        int i = 0;
        while (i < end && asciiDigit(value.charAt(i))) i++;
        if (i == 0) return false;
        if (i == end) return true;
        if (value.charAt(i++) != '.') return false;
        int fractionStart = i;
        while (i < end && asciiDigit(value.charAt(i))) i++;
        return i > fractionStart && i == end;
    }

    private static boolean asciiDigit(char value) {
        return value >= '0' && value <= '9';
    }

    public boolean isDefinite(boolean parentDefinite) {
        return kind == Kind.LOGICAL || (kind == Kind.FRACTION && parentDefinite);
    }

    /** An indefinite percentage behaves as auto; a finite upper bound alone is not a definite size. */
    public float resolve(float parentMain, boolean parentDefinite, float intrinsic) {
        if (!isDefinite(parentDefinite)) return intrinsic;
        if (kind == Kind.LOGICAL) return value;
        if (!Float.isFinite(parentMain) || parentMain < 0.0f) {
            throw new IllegalArgumentException("Invalid definite flex reference");
        }
        double result = (double) parentMain * value;
        if (result > Float.MAX_VALUE) throw new IllegalArgumentException("Flex basis overflow");
        return (float) result;
    }
}
