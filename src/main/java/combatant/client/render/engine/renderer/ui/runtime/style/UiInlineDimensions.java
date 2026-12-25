/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.Map;

/** Sparse replacements for border-box dimensions, bounds and aspect ratio. */
record UiInlineDimensions(Extent width, Extent height, Extent minWidth, Extent minHeight,
                          Extent maxWidth, Extent maxHeight, Float aspectRatio) {
    record Extent(Float logical, float fraction, UiSizingPolicy policy) {}

    static UiInlineDimensions parse(Map<String, Object> values) {
        Extent width = extent(values.get("width"), "width", true);
        Extent height = extent(values.get("height"), "height", true);
        Extent minWidth = extent(values.get("minwidth"), "minWidth", false);
        Extent minHeight = extent(values.get("minheight"), "minHeight", false);
        Extent maxWidth = extent(values.get("maxwidth"), "maxWidth", false);
        Extent maxHeight = extent(values.get("maxheight"), "maxHeight", false);
        Float ratio = ratio(values.get("aspectratio"));
        if (width == null && height == null && minWidth == null && minHeight == null
                && maxWidth == null && maxHeight == null && ratio == null) return null;
        return new UiInlineDimensions(width, height, minWidth, minHeight, maxWidth, maxHeight, ratio);
    }

    private static Extent extent(Object raw, String key, boolean policies) {
        if (raw == null) return null;
        if (policies && raw instanceof String text) {
            UiSizingPolicy policy = switch (text) {
                case "auto" -> UiSizingPolicy.AUTO;
                case "fill" -> UiSizingPolicy.FILL;
                case "fit" -> UiSizingPolicy.FIT;
                default -> null;
            };
            if (policy != null) return new Extent(null, UiRelativeSizing.UNSET, policy);
        }
        try {
            UiFlexBasis size = UiFlexBasis.parseInline(raw);
            if (size.kind() == UiFlexBasis.Kind.LOGICAL) {
                return new Extent(size.value(), UiRelativeSizing.UNSET, UiSizingPolicy.AUTO);
            }
            if (size.kind() == UiFlexBasis.Kind.FRACTION) {
                return new Extent(null, size.value(), UiSizingPolicy.AUTO);
            }
        } catch (IllegalArgumentException ignored) {
            // Report the authored dimension, rather than the shared percentage parser's field name.
        }
        throw new IllegalArgumentException("UI inline style '" + key
                + "' must be a nonnegative finite native float or unsigned decimal percentage"
                + (policies ? ", or auto/fill/fit." : "."));
    }

    private static Float ratio(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            float nativeValue = (float) value;
            if (Double.isFinite(value) && Float.isFinite(nativeValue)
                    && (value == 0.0 || (value > 0.0 && nativeValue > 0.0f))) {
                return nativeValue == 0.0f ? 0.0f : nativeValue;
            }
        }
        throw new IllegalArgumentException("UI inline style 'aspectRatio' must be a positive finite native float or zero.");
    }

    static float fraction(Extent extent, float inherited) {
        return extent == null ? inherited : extent.fraction();
    }
}
