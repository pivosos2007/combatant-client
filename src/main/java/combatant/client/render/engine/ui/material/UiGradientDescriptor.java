/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.ui.geometry.UiRect;

import java.util.Objects;

/**
 * Immutable authored gradient. Stop fractions are domain units, lengths and linear offsets are logical pixels.
 * NaN fractions represent omitted positions; their length must be zero. Conic stops accept domain fractions only.
 */
public final class UiGradientDescriptor {
    private final UiGradient.Domain logicalDomain;
    private final UiGradientStops.Spread spread;
    private final UiGradientStops.Interpolation interpolation;
    private final UiGradientStops fixedStops;
    private final float[] fractions;
    private final float[] lengthsPx;
    private final int[] colors;

    public UiGradientDescriptor(UiGradient.Domain logicalDomain, float[] fractions, float[] lengthsPx,
                                int[] colors, UiGradientStops.Spread spread,
                                UiGradientStops.Interpolation interpolation) {
        this.logicalDomain = Objects.requireNonNull(logicalDomain, "domain");
        this.spread = Objects.requireNonNull(spread, "spread");
        this.interpolation = Objects.requireNonNull(interpolation, "interpolation");
        float[] positions = Objects.requireNonNull(fractions, "fractions").clone();
        int[] argb = Objects.requireNonNull(colors, "colors").clone();
        float[] lengths = lengthsPx == null ? null : lengthsPx.clone();
        int n = argb.length;
        if (n == 0 || positions.length != n || (lengths != null && lengths.length != n))
            throw new IllegalArgumentException("Gradient stop arrays must have the same nonzero length");
        Math.addExact(16, Math.multiplyExact(n, 8));
        boolean hasLengths = false;
        for (int i = 0; i < n; i++) {
            float position = positions[i], length = lengths == null ? 0f : lengths[i];
            if (!Float.isFinite(length) || (Float.isNaN(position) && length != 0f)
                    || (!Float.isNaN(position) && !Float.isFinite(position)))
                throw new IllegalArgumentException("Invalid gradient stop position at " + i);
            hasLengths |= length != 0f;
        }
        if (hasLengths && logicalDomain instanceof UiGradient.Conic)
            throw new IllegalArgumentException("Conic gradient stops require angular domain units");
        if (hasLengths) {
            this.fractions = positions;
            this.lengthsPx = lengths;
            this.colors = argb;
            this.fixedStops = null;
        } else {
            this.fractions = null;
            this.lengthsPx = null;
            this.colors = null;
            this.fixedStops = UiGradientStops.of(positions, argb, spread, interpolation);
        }
    }

    /** Creates a render-thread binding for one retained fill or stroke slot. */
    public Binding bind() {
        return new Binding(this);
    }

    /** Retain one per native property; the descriptor remains immutable and shareable. */
    public static final class Binding {
        private final UiGradientDescriptor descriptor;
        private final Resolver resolver = new Resolver();
        private UiPaint base;
        private UiPaint effective;
        private float opacity;

        private Binding(UiGradientDescriptor descriptor) {
            this.descriptor = descriptor;
        }

        /** Resolves authored stops in the encoder's reference space and applies source opacity once. */
        public UiPaint resolve(UiRect bounds, float scale, float alpha) {
            UiPaint resolved = resolver.resolve(descriptor, bounds, scale);
            float factor = Float.isFinite(alpha) ? Math.clamp(alpha, 0f, 1f) : 0f;
            if (base != resolved || factor != opacity) {
                effective = factor == 1f ? resolved : resolved.withAlphaScale(factor);
                base = resolved;
                opacity = factor;
            }
            return effective;
        }
    }

    /**
     * Resolves the paint for the encoder's reference rectangle, before any subsequent model transform.
     * The scale converts logical pixels to the rectangle's coordinate units; it must be finite and positive.
     * Size-dependent invalid stop ranges (including zero repeat period) are rejected at resolution.
     */
    public UiPaint resolve(UiRect renderBounds, float logicalToRenderScale) {
        validateReference(renderBounds, logicalToRenderScale);
        return resolveValidated(renderBounds, logicalToRenderScale);
    }

    private UiPaint resolveValidated(UiRect bounds, float scale) {
        UiGradient.Domain domain = logicalDomain;
        if (scale != 1f && domain instanceof UiGradient.Linear linear && linear.offsetPx() != 0f) {
            domain = new UiGradient.Linear(linear.angleDeg(), linear.offsetPx() * scale);
        }
        UiGradient.Parameters parameters = domain.resolve(bounds);
        UiGradientStops stops = fixedStops;
        if (stops == null) {
            double logicalBasis = parameters.stopBasisPx() / scale;
            stops = UiGradientStops.resolve(fractions, lengthsPx, colors, logicalBasis, spread, interpolation);
        }
        return UiPaint.gradient(new UiGradient(domain, stops));
    }

    private static void validateReference(UiRect bounds, float scale) {
        Objects.requireNonNull(bounds, "gradient reference bounds");
        if (!Float.isFinite(scale) || !(scale > 0f)
                || !Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y())
                || !Float.isFinite(bounds.width()) || !(bounds.width() > 0f)
                || !Float.isFinite(bounds.height()) || !(bounds.height() > 0f))
            throw new IllegalArgumentException("Positive finite gradient reference dimensions and scale required");
    }

    /**
     * One-entry resolution cache for a retained paint slot. Render-thread confined; stores no GPU resources.
     * Origin changes do not affect local gradient coordinates. Clear on slot disposal.
     * A failed resolution leaves the previous successful entry intact.
     */
    public static final class Resolver {
        private UiGradientDescriptor descriptor;
        private float width;
        private float height;
        private float scale;
        private UiPaint paint;

        public UiPaint resolve(UiGradientDescriptor descriptor, UiRect renderBounds, float logicalToRenderScale) {
            Objects.requireNonNull(descriptor, "gradient descriptor");
            validateReference(renderBounds, logicalToRenderScale);
            if (this.descriptor == descriptor && width == renderBounds.width()
                    && height == renderBounds.height() && scale == logicalToRenderScale) return paint;
            UiPaint resolved = descriptor.resolveValidated(renderBounds, logicalToRenderScale);
            this.descriptor = descriptor;
            width = renderBounds.width();
            height = renderBounds.height();
            scale = logicalToRenderScale;
            paint = resolved;
            return resolved;
        }

        public void clear() {
            descriptor = null;
            paint = null;
        }
    }
}
