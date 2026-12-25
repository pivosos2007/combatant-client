/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.Objects;

/**
 * Immutable requested sampler state, independent of any native sampler or image allocation.
 * Construction checks portable combinations; device/view capabilities and permitted losses are
 * negotiated separately by {@link RhiSamplerFallback}. No allocation, mip initialization or
 * shader binding is implied. Record equality compares the requested state, not hardware identity.
 *
 * @param u addressing along the U coordinate
 * @param v addressing along the V coordinate
 * @param w addressing along the W coordinate
 * @param minification in-level filter for minification
 * @param magnification in-level filter for magnification
 * @param mipmaps selection or interpolation of mip levels
 * @param lod view-relative mip-level bias and bounds
 * @param maxAnisotropy requested integer anisotropy factor, at least one
 * @param borderColor fixed or normalized custom border value
 * @param comparison depth-reference comparison operation, or disabled
 * @param reduction weighted average or minimum/maximum reduction
 * @param cubicWeights cubic kernel; nondefault values require cubic filtering
 */
public record RhiSamplerSpec(Address u, Address v, Address w, Filter minification,
                             Filter magnification, Mipmaps mipmaps, Lod lod, int maxAnisotropy,
                             BorderColor borderColor, Comparison comparison, Reduction reduction,
                             CubicWeights cubicWeights) {
    /**
     * Addressing of coordinates outside the sampled extent; native mirror-clamp support is optional.
     */
    public enum Address {
        CLAMP_TO_EDGE, REPEAT, MIRRORED_REPEAT, CLAMP_TO_BORDER, MIRROR_CLAMP_TO_EDGE;

        /**
         * Returns true only for repeat and mirrored repeat, not mirror-clamp.
         */
        public boolean periodic() { return this == REPEAT || this == MIRRORED_REPEAT; }
    }

    /**
     * Border value in the sampled component space; not a color-space conversion or format capability.
     */
    public sealed interface BorderColor permits FixedBorderColor, CustomBorderColor {
        FixedBorderColor TRANSPARENT_BLACK = FixedBorderColor.TRANSPARENT_BLACK;
        FixedBorderColor OPAQUE_BLACK = FixedBorderColor.OPAQUE_BLACK;
        FixedBorderColor OPAQUE_WHITE = FixedBorderColor.OPAQUE_WHITE;

        /**
         * Validates normalized RGBA in the sampled format's component space, not an encoded ARGB integer.
         * Canonical black/white values matching a built-in color are returned as fixed colors.
         *
         * @param red red component in [0, 1]
         * @param green green component in [0, 1]
         * @param blue blue component in [0, 1]
         * @param alpha alpha component in [0, 1]
         * @return fixed color for an exact built-in match; otherwise a custom color
         * @throws IllegalArgumentException if any channel is non-finite or outside the range
         */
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
    /**
     * Native fixed border-color choices; unlike custom colors, these need no custom-color reservation.
     */
    public enum FixedBorderColor implements BorderColor { TRANSPARENT_BLACK, OPAQUE_BLACK, OPAQUE_WHITE }

    /** Custom normalized RGBA. Native admission currently restricts this to RGBA8_UNORM 2D views. */
    public record CustomBorderColor(float red, float green, float blue, float alpha) implements BorderColor {
        /**
         * Validates each normalized component and canonicalizes signed zero for record equality.
         * @throws IllegalArgumentException if any channel is non-finite or outside [0, 1]
         */
        public CustomBorderColor {
            red = channel(red); green = channel(green); blue = channel(blue); alpha = channel(alpha);
        }

        /**
         * Validates one normalized component and returns positive zero for either signed zero.
         */
        private static float channel(float value) {
            if (!Float.isFinite(value) || value < 0f || value > 1f)
                throw new IllegalArgumentException("Custom border components must be finite normalized values");
            return value == 0f ? 0f : value;
        }
    }
    /**
     * Depth-reference operation; non-disabled comparison requires a compatible sampled depth view and shader.
     */
    public enum Comparison { DISABLED, NEVER, LESS, EQUAL, LESS_OR_EQUAL, GREATER, NOT_EQUAL, GREATER_OR_EQUAL, ALWAYS }
    /**
     * Reduction of sampled values; MIN/MAX are not interchangeable with weighted averaging.
     */
    public enum Reduction { WEIGHTED_AVERAGE, MIN, MAX }
    /**
     * Within-level filtering; cubic admission depends on the device and sampled view.
     */
    public enum Filter { NEAREST, LINEAR, CUBIC }
    /**
     * Kernel selection for cubic filtering; nondefault choices need separate native support.
     */
    public enum CubicWeights { CATMULL_ROM, ZERO_TANGENT_CARDINAL, B_SPLINE, MITCHELL_NETRAVALI }
    /**
     * Mip-level selection policy, independent of the within-level filters.
     */
    public enum Mipmaps { DISABLED, NEAREST_LEVEL, LINEAR_LEVELS }

    /**
     * Immutable view-relative LOD state expressed in mip levels. Bias can be signed; bounds are
     * finite and ordered. Device limits and actual view level count are checked during negotiation.
     *
     * @param bias additive level bias
     * @param minLevel lower level bound, nonnegative
     * @param maxLevel upper level bound, at least minLevel
     */
    public record Lod(float bias, float minLevel, float maxLevel) {
        /**
         * Default zero bias, lower bound zero and upper bound 1000; not a physical mip count.
         */
        public static final Lod DEFAULT = new Lod(0f, 0f, 1000f);

        /**
         * Validates the finite range and normalizes signed zeros.
         * @throws IllegalArgumentException for non-finite values, negative minimum or inverted bounds
         */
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

    /**
     * Validates logical combinations without checking the active device or allocating resources.
     * Disabled mipmaps require the default LOD and anisotropy one. Cubic excludes comparison,
     * min/max reduction and anisotropy above one. A nondefault border requires a border axis;
     * custom border values are not silently canonicalized by this constructor.
     *
     * @throws NullPointerException if a required component is null
     * @throws IllegalArgumentException if a combination violates the portable descriptor rules
     */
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

    /**
     * Selects the default Catmull-Rom kernel; canonical validation still applies.
     */
    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy, BorderColor borderColor, Comparison comparison, Reduction reduction) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, borderColor, comparison, reduction, CubicWeights.CATMULL_ROM);
    }

    /**
     * Selects weighted-average reduction and the default cubic kernel.
     */
    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy, BorderColor borderColor, Comparison comparison) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, borderColor, comparison, Reduction.WEIGHTED_AVERAGE);
    }

    /**
     * Selects transparent-black border, disabled comparison and weighted-average reduction.
     */
    public RhiSamplerSpec(Address u, Address v, Address w, Filter min, Filter mag, Mipmaps mipmaps,
                          Lod lod, int maxAnisotropy) {
        this(u, v, w, min, mag, mipmaps, lod, maxAnisotropy, BorderColor.TRANSPARENT_BLACK, Comparison.DISABLED);
    }

    /**
     * Two-axis convenience descriptor with W clamped to edge, default LOD and anisotropy one.
     */
    public RhiSamplerSpec(Address u, Address v, Filter min, Filter mag, Mipmaps mipmaps) {
        this(u, v, Address.CLAMP_TO_EDGE, min, mag, mipmaps, Lod.DEFAULT, 1);
    }

    /**
     * Returns this descriptor if unchanged, otherwise a new validated descriptor.
     * All other requested components are preserved; no automatic negotiation is performed.
     * @param value requested anisotropy factor
     * @return descriptor with the requested component
     * @throws IllegalArgumentException if the resulting combination is invalid
     */
    public RhiSamplerSpec withMaxAnisotropy(int value) {
        return value == maxAnisotropy ? this
                : new RhiSamplerSpec(u, v, w, minification, magnification, mipmaps, lod, value, borderColor, comparison, reduction, cubicWeights);
    }

    /**
     * Returns this descriptor if unchanged, otherwise a new validated descriptor.
     * All other requested components are preserved; no automatic negotiation is performed.
     * @param value requested border value
     * @return descriptor with the requested component
     * @throws IllegalArgumentException if the resulting combination is invalid
     * @throws NullPointerException if value is null
     */
    public RhiSamplerSpec withBorderColor(BorderColor value) {
        return Objects.equals(value, borderColor) ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, value, comparison, reduction, cubicWeights);
    }

    /**
     * Returns this descriptor if unchanged, otherwise a new validated descriptor.
     * All other requested components are preserved; no automatic negotiation is performed.
     * @param value requested depth comparison
     * @return descriptor with the requested component
     * @throws IllegalArgumentException if the resulting combination is invalid
     * @throws NullPointerException if value is null
     */
    public RhiSamplerSpec withComparison(Comparison value) {
        return value == comparison ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, value, reduction, cubicWeights);
    }

    /**
     * Returns this descriptor if unchanged, otherwise a new validated descriptor.
     * All other requested components are preserved; no automatic negotiation is performed.
     * @param value requested reduction
     * @return descriptor with the requested component
     * @throws IllegalArgumentException if the resulting combination is invalid
     * @throws NullPointerException if value is null
     */
    public RhiSamplerSpec withReduction(Reduction value) {
        return value == reduction ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, comparison, value, cubicWeights);
    }

    /**
     * Returns this descriptor if unchanged, otherwise a new validated descriptor.
     * All other requested components are preserved; no automatic negotiation is performed.
     * @param value requested cubic kernel
     * @return descriptor with the requested component
     * @throws IllegalArgumentException if the resulting combination is invalid
     * @throws NullPointerException if value is null
     */
    public RhiSamplerSpec withCubicWeights(CubicWeights value) {
        return value == cubicWeights ? this : new RhiSamplerSpec(u, v, w, minification, magnification,
                mipmaps, lod, maxAnisotropy, borderColor, comparison, reduction, value);
    }

    /**
     * Returns whether any axis requests mirror-clamp-to-edge.
     */
    public boolean usesMirrorClamp() {
        return u == Address.MIRROR_CLAMP_TO_EDGE || v == Address.MIRROR_CLAMP_TO_EDGE || w == Address.MIRROR_CLAMP_TO_EDGE;
    }

    /**
     * Returns whether any axis requests clamp-to-border.
     */
    public boolean usesBorder() {
        return u == Address.CLAMP_TO_BORDER || v == Address.CLAMP_TO_BORDER || w == Address.CLAMP_TO_BORDER;
    }

    /**
     * All-axis edge clamp and nearest filtering, with mipmaps disabled.
     */
    public static final RhiSamplerSpec CLAMP_NEAREST = uniform(Address.CLAMP_TO_EDGE, Filter.NEAREST);
    /**
     * All-axis edge clamp and linear filtering, with mipmaps disabled.
     */
    public static final RhiSamplerSpec CLAMP_LINEAR = uniform(Address.CLAMP_TO_EDGE, Filter.LINEAR);

    /**
     * Creates a descriptor using the same address mode on all axes and the same filter for
     * minification and magnification; mipmaps are disabled.
     * @param address requested addressing on every axis
     * @param filter requested in-level filter
     * @return validated descriptor, not a native sampler
     */
    public static RhiSamplerSpec uniform(Address address, Filter filter) {
        return new RhiSamplerSpec(address, address, address, filter, filter, Mipmaps.DISABLED, Lod.DEFAULT, 1);
    }
}
