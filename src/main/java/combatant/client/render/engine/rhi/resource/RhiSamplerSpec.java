/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.Objects;

public record RhiSamplerSpec(Address u, Address v, Address w, Filter minification,
                             Filter magnification, Mipmaps mipmaps, Lod lod, int maxAnisotropy,
                             BorderColor borderColor, Comparison comparison, Reduction reduction,
                             CubicWeights cubicWeights) {
    public enum Address {
        CLAMP_TO_EDGE, REPEAT, MIRRORED_REPEAT, CLAMP_TO_BORDER, MIRROR_CLAMP_TO_EDGE;

        public boolean periodic() { return this == REPEAT || this == MIRRORED_REPEAT; }
    }

    public sealed interface BorderColor permits FixedBorderColor, CustomBorderColor {
        FixedBorderColor TRANSPARENT_BLACK = FixedBorderColor.TRANSPARENT_BLACK;
        FixedBorderColor OPAQUE_BLACK = FixedBorderColor.OPAQUE_BLACK;
        FixedBorderColor OPAQUE_WHITE = FixedBorderColor.OPAQUE_WHITE;

        /** Normalized RGBA in the sampled format's component space, not an encoded ARGB integer. */
        static BorderColor rgba(float red, float green, float blue, float alpha) {
            var color = new CustomBorderColor(red, green, blue, alpha);
            if (red == 0f && green == 0f && blue == 0f) {
                if (alpha == 0f) return TRANSPARENT_BLACK;
                if (alpha == 1f) return OPAQUE_BLACK;
            }
            if (red == 1f && green == 1f && blue == 1f && alpha == 1f) return OPAQUE_WHITE;
            return color;
        }
    }
    public enum FixedBorderColor implements BorderColor { TRANSPARENT_BLACK, OPAQUE_BLACK, OPAQUE_WHITE }

    /** Custom normalized RGBA. Native admission currently restricts this to RGBA8_UNORM 2D views. */
    public record CustomBorderColor(float red, float green, float blue, float alpha) implements BorderColor {
        public CustomBorderColor {
            red = channel(red); green = channel(green); blue = channel(blue); alpha = channel(alpha);
        }

        private static float channel(float value) {
            if (!Float.isFinite(value) || value < 0f || value > 1f)
                throw new IllegalArgumentException("Custom border components must be finite normalized values");
            return value == 0f ? 0f : value;
        }
    }
    public enum Comparison { DISABLED, NEVER, LESS, EQUAL, LESS_OR_EQUAL, GREATER, NOT_EQUAL, GREATER_OR_EQUAL, ALWAYS }
    public enum Reduction { WEIGHTED_AVERAGE, MIN, MAX }
    public enum Filter { NEAREST, LINEAR, CUBIC }
    public enum CubicWeights { CATMULL_ROM, ZERO_TANGENT_CARDINAL, B_SPLINE, MITCHELL_NETRAVALI }
    public enum Mipmaps { DISABLED, NEAREST_LEVEL, LINEAR_LEVELS }

    public record Lod(float bias, float minLevel, float maxLevel) {
        public static final Lod DEFAULT = new Lod(0f, 0f, 1000f);

        public Lod {
            if (!Float.isFinite(bias) || !Float.isFinite(minLevel) || !Float.isFinite(maxLevel)
                    || minLevel < 0f || maxLevel < minLevel)
                throw new IllegalArgumentException("Invalid sampler LOD range or bias");
            // Canonical zero preserves descriptor equality for equivalent native states.
            if (bias == 0f) bias = 0f;
            if (minLevel == 0f) minLevel = 0f;
            if (maxLevel == 0f) maxLevel = 0f;
        }
    }

    public RhiSamplerSpec {
        Objects.requireNonNull(u, "u");
        Objects.requireNonNull(v, "v");
        Objects.requireNonNull(w, "w");
        Objects.requireNonNull(minification, "minification");
        Objects.requireNonNull(magnification, "magnification");
        Objects.requireNonNull(mipmaps, "mipmaps");
        Objects.requireNonNull(lod, "lod");
        Objects.requireNonNull(borderColor, "borderColor");
        Objects.requireNonNull(comparison, "comparison");
        Objects.requireNonNull(reduction, "reduction");
        Objects.requireNonNull(cubicWeights, "cubicWeights");
        if (cubicWeights != CubicWeights.CATMULL_ROM && minification != Filter.CUBIC && magnification != Filter.CUBIC)
            throw new IllegalArgumentException("Selectable cubic weights require a cubic filter");
        // EXT cubic prohibits anisotropy; the common contract also excludes depth-reference
        // and reduction combinations until their view-specific semantics are exposed.
        if ((minification == Filter.CUBIC || magnification == Filter.CUBIC)
                && (maxAnisotropy != 1 || comparison != Comparison.DISABLED || reduction != Reduction.WEIGHTED_AVERAGE))
            throw new IllegalArgumentException("Cubic filtering requires anisotropy 1, no comparison and weighted average");
        if (comparison != Comparison.DISABLED && reduction != Reduction.WEIGHTED_AVERAGE)
            throw new IllegalArgumentException("Depth comparison cannot use min/max reduction in the portable RHI");
        if (u != Address.CLAMP_TO_BORDER && v != Address.CLAMP_TO_BORDER && w != Address.CLAMP_TO_BORDER
                && borderColor != BorderColor.TRANSPARENT_BLACK)
            throw new IllegalArgumentException("Border color requires clamp-to-border addressing");
        if (maxAnisotropy < 1) throw new IllegalArgumentException("Anisotropy must be at least one");
        if (mipmaps == Mipmaps.DISABLED && (!lod.equals(Lod.DEFAULT) || maxAnisotropy != 1))
            throw new IllegalArgumentException("Disabled mipmaps require default LOD and anisotropy 1");
    }

    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy, BorderColor borderColor, Comparison comparison, Reduction reduction) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, borderColor, comparison, reduction, CubicWeights.CATMULL_ROM);
    }

    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy, BorderColor borderColor, Comparison comparison) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, borderColor, comparison, Reduction.WEIGHTED_AVERAGE);
    }

    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, BorderColor.TRANSPARENT_BLACK, Comparison.DISABLED);
    }

    public RhiSamplerSpec(Address u, Address v, Filter min, Filter mag, Mipmaps mipmaps) {
        this(u, v, Address.CLAMP_TO_EDGE, min, mag, mipmaps, Lod.DEFAULT, 1);
    }

    public RhiSamplerSpec withMaxAnisotropy(int value) {
        return value == maxAnisotropy ? this
                : new RhiSamplerSpec(u, v, w, minification, magnification, mipmaps, lod, value, borderColor, comparison, reduction, cubicWeights);
    }

    public RhiSamplerSpec withBorderColor(BorderColor value) {
        return Objects.equals(value, borderColor) ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, value, comparison, reduction, cubicWeights);
    }

    public RhiSamplerSpec withComparison(Comparison value) {
        return value == comparison ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, value, reduction, cubicWeights);
    }

    public RhiSamplerSpec withReduction(Reduction value) {
        return value == reduction ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, comparison, value, cubicWeights);
    }

    public RhiSamplerSpec withCubicWeights(CubicWeights value) {
        return value == cubicWeights ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, comparison, reduction, value);
    }

    public boolean usesMirrorClamp() {
        return u == Address.MIRROR_CLAMP_TO_EDGE || v == Address.MIRROR_CLAMP_TO_EDGE || w == Address.MIRROR_CLAMP_TO_EDGE;
    }

    public boolean usesBorder() {
        return u == Address.CLAMP_TO_BORDER || v == Address.CLAMP_TO_BORDER || w == Address.CLAMP_TO_BORDER;
    }

    public static final RhiSamplerSpec CLAMP_NEAREST = uniform(Address.CLAMP_TO_EDGE, Filter.NEAREST);
    public static final RhiSamplerSpec CLAMP_LINEAR = uniform(Address.CLAMP_TO_EDGE, Filter.LINEAR);

    public static RhiSamplerSpec uniform(Address address, Filter filter) {
        return new RhiSamplerSpec(address, address, address, filter, filter, Mipmaps.DISABLED, Lod.DEFAULT, 1);
    }
}
