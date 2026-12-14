/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Negotiates an effective hardware state before native allocation; never retries driver errors. */
public final class RhiSamplerFallback {
    private RhiSamplerFallback() {}

    public enum Reason {
        ANISOTROPY_LIMIT, LOD_BIAS_LIMIT, FORMAT_FILTERING, UNINITIALIZED_MIPS, MIN_LOD_OUTSIDE_VIEW,
        REDUCTION_DEVICE, REDUCTION_FORMAT, CUBIC_DEVICE, CUBIC_FORMAT_OR_VIEW, MIRROR_CLAMP_DEVICE, CUBIC_WEIGHTS_DEVICE
    }

    /** Each allowed loss is explicit. Mirror-clamp loss is separate from QUALITY; border colors are never substituted. */
    public record Policy(Set<Reason> allowed) {
        public static final Policy EXACT = new Policy(Set.of());
        public static final Policy ANISOTROPY_ONLY = new Policy(Set.of(Reason.ANISOTROPY_LIMIT));
        // Averaging can invalidate a conservative min/max result. Changing a retained cubic kernel also requires explicit permission.
        public static final Policy QUALITY = new Policy(Set.of(Reason.ANISOTROPY_LIMIT, Reason.LOD_BIAS_LIMIT,
                Reason.FORMAT_FILTERING, Reason.UNINITIALIZED_MIPS, Reason.MIN_LOD_OUTSIDE_VIEW,
                Reason.CUBIC_DEVICE, Reason.CUBIC_FORMAT_OR_VIEW));

        public Policy {
            allowed = Set.copyOf(allowed);
        }
    }

    public record Resolution(RhiSamplerSpec requested, RhiSamplerSpec effective, Set<Reason> reasons) {
        public Resolution {
            Objects.requireNonNull(requested, "requested");
            Objects.requireNonNull(effective, "effective");
            reasons = Set.copyOf(reasons);
        }

        public boolean degraded() { return !reasons.isEmpty(); }
    }

    public static Resolution resolve(RhiSamplerSpec requested, SamplerCache.MipChain chain, int viewLevels,
                                     RhiSamplerCapabilities capabilities, Policy policy) {
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(chain, "chain");
        Objects.requireNonNull(capabilities, "capabilities");
        Objects.requireNonNull(policy, "policy");
        // Comparison changes the sampling result type/operation, not just its quality.
        if (requested.comparison() != RhiSamplerSpec.Comparison.DISABLED && !capabilities.depthComparison())
            throw new IllegalArgumentException("Comparison sampler requires a supported depth-only texture view");
        if (viewLevels < 1) throw new IllegalArgumentException("Empty sampled mip view");
        var reasons = EnumSet.noneOf(Reason.class);
        var u = requested.u();
        var v = requested.v();
        var w = requested.w();
        if (requested.usesMirrorClamp() && !capabilities.mirrorClamp()) {
            require(policy, reasons, Reason.MIRROR_CLAMP_DEVICE);
            u = mirrorClampFallback(u); v = mirrorClampFallback(v); w = mirrorClampFallback(w);
        }
        // A custom color is authored content, not a quality preference. Never invent a substitute.
        if (requested.borderColor() instanceof RhiSamplerSpec.CustomBorderColor
                && capabilities.customBorderSupport() != RhiSamplerCapabilities.CustomBorderSupport.SUPPORTED)
            throw new IllegalArgumentException("Native custom border unavailable: " + capabilities.customBorderSupport());
        var min = requested.minification();
        var mag = requested.magnification();
        var mipmaps = requested.mipmaps();
        var lod = requested.lod();
        int anisotropy = requested.maxAnisotropy();
        var reduction = requested.reduction();
        var cubicWeights = requested.cubicWeights();
        if (reduction != RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE) {
            switch (capabilities.reductionSupport()) {
                case SUPPORTED -> { }
                case DEVICE_UNAVAILABLE -> {
                    require(policy, reasons, Reason.REDUCTION_DEVICE);
                    reduction = RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE;
                }
                case FORMAT_UNSUPPORTED -> {
                    require(policy, reasons, Reason.REDUCTION_FORMAT);
                    reduction = RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE;
                }
            }
        }

        if (min == RhiSamplerSpec.Filter.CUBIC || mag == RhiSamplerSpec.Filter.CUBIC) {
            var reason = switch (capabilities.cubicSupport()) {
                case SUPPORTED -> null;
                case DEVICE_UNAVAILABLE -> Reason.CUBIC_DEVICE;
                case FORMAT_OR_VIEW_UNSUPPORTED -> Reason.CUBIC_FORMAT_OR_VIEW;
            };
            if (reason != null) {
                require(policy, reasons, reason);
                if (min == RhiSamplerSpec.Filter.CUBIC) min = RhiSamplerSpec.Filter.LINEAR;
                if (mag == RhiSamplerSpec.Filter.CUBIC) mag = RhiSamplerSpec.Filter.LINEAR;
                // The filter itself was replaced, so no cubic kernel remains to select.
                cubicWeights = RhiSamplerSpec.CubicWeights.CATMULL_ROM;
            } else if (cubicWeights != RhiSamplerSpec.CubicWeights.CATMULL_ROM && !capabilities.selectableCubicWeights()) {
                require(policy, reasons, Reason.CUBIC_WEIGHTS_DEVICE);
                cubicWeights = RhiSamplerSpec.CubicWeights.CATMULL_ROM;
            }
        }
        if (mipmaps != RhiSamplerSpec.Mipmaps.DISABLED && chain != SamplerCache.MipChain.COMPLETE) {
            require(policy, reasons, Reason.UNINITIALIZED_MIPS);
            mipmaps = RhiSamplerSpec.Mipmaps.DISABLED;
            lod = RhiSamplerSpec.Lod.DEFAULT;
            anisotropy = 1;
        }
        if (reduction == RhiSamplerSpec.Reduction.WEIGHTED_AVERAGE && !capabilities.linearFiltering()
                && (min == RhiSamplerSpec.Filter.LINEAR
                || mag == RhiSamplerSpec.Filter.LINEAR || mipmaps == RhiSamplerSpec.Mipmaps.LINEAR_LEVELS
                || anisotropy > 1)) {
            require(policy, reasons, Reason.FORMAT_FILTERING);
            // Independent in-level modes: a supported cubic mode must not be discarded
            // just because the other mode or inter-level linear interpolation is unsupported.
            if (min == RhiSamplerSpec.Filter.LINEAR) min = RhiSamplerSpec.Filter.NEAREST;
            if (mag == RhiSamplerSpec.Filter.LINEAR) mag = RhiSamplerSpec.Filter.NEAREST;
            if (mipmaps == RhiSamplerSpec.Mipmaps.LINEAR_LEVELS) mipmaps = RhiSamplerSpec.Mipmaps.NEAREST_LEVEL;
            anisotropy = 1;
        }
        if (anisotropy > capabilities.maxAnisotropy()) {
            require(policy, reasons, Reason.ANISOTROPY_LIMIT);
            anisotropy = capabilities.maxAnisotropy();
        }
        if (Math.abs(lod.bias()) > capabilities.maxLodBias()) {
            require(policy, reasons, Reason.LOD_BIAS_LIMIT);
            float limit = capabilities.maxLodBias();
            lod = new RhiSamplerSpec.Lod(Math.clamp(lod.bias(), -limit, limit), lod.minLevel(), lod.maxLevel());
        }
        if (mipmaps != RhiSamplerSpec.Mipmaps.DISABLED && lod.minLevel() > viewLevels - 1) {
            require(policy, reasons, Reason.MIN_LOD_OUTSIDE_VIEW);
            lod = new RhiSamplerSpec.Lod(lod.bias(), viewLevels - 1, lod.maxLevel());
        }
        var effective = reasons.isEmpty() ? requested : new RhiSamplerSpec(u, v, w,
                min, mag, mipmaps, lod, anisotropy, requested.borderColor(), requested.comparison(), reduction, cubicWeights);
        return new Resolution(requested, effective, reasons);
    }

    private static RhiSamplerSpec.Address mirrorClampFallback(RhiSamplerSpec.Address address) {
        return address == RhiSamplerSpec.Address.MIRROR_CLAMP_TO_EDGE ? RhiSamplerSpec.Address.CLAMP_TO_EDGE : address;
    }

    private static void require(Policy policy, EnumSet<Reason> reasons, Reason reason) {
        if (!policy.allowed().contains(reason))
            throw new IllegalArgumentException("Native sampler fallback not permitted: " + reason);
        reasons.add(reason);
    }
}
