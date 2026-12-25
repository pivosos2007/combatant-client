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

    /**
     * Explicit semantic or quality changes made during negotiation. Each encountered reason must be permitted.
     */
    public enum Reason {
        ANISOTROPY_LIMIT, LOD_BIAS_LIMIT, FORMAT_FILTERING, UNINITIALIZED_MIPS, MIN_LOD_OUTSIDE_VIEW,
        REDUCTION_DEVICE, REDUCTION_FORMAT, CUBIC_DEVICE, CUBIC_FORMAT_OR_VIEW, MIRROR_CLAMP_DEVICE, CUBIC_WEIGHTS_DEVICE
    }

    /** Each allowed loss is explicit. Mirror-clamp loss is separate from QUALITY; border colors are never substituted. */
    public record Policy(Set<Reason> allowed) {
        /**
         * No descriptor degradation is permitted. Allocation can still fail.
         */
        public static final Policy EXACT = new Policy(Set.of());
        /**
         * Only an anisotropy limit reduction is permitted.
         */
        public static final Policy ANISOTROPY_ONLY = new Policy(Set.of(Reason.ANISOTROPY_LIMIT));
        // Averaging can invalidate a conservative min/max result. Changing a retained cubic kernel also requires explicit permission.
        /**
         * Allows listed filtering/LOD losses, but not mirror-clamp loss, min/max reduction changes
         * or substitution of a retained cubic kernel. Custom border and comparison remain exact.
         */
        public static final Policy QUALITY = new Policy(Set.of(Reason.ANISOTROPY_LIMIT, Reason.LOD_BIAS_LIMIT,
                Reason.FORMAT_FILTERING, Reason.UNINITIALIZED_MIPS, Reason.MIN_LOD_OUTSIDE_VIEW,
                Reason.CUBIC_DEVICE, Reason.CUBIC_FORMAT_OR_VIEW));

        /**
         * Snapshots the allowed-reason set.
         * @throws NullPointerException if the set or any element is null
         */
        public Policy {
            allowed = Set.copyOf(allowed);
        }
    }

    /**
     * Negotiated logical state, before native allocation. Reasons report the encountered
     * permitted losses, not driver errors or a proof that a native object exists. The public
     * constructor snapshots the set but does not independently verify the negotiation.
     * @param requested original requested descriptor
     * @param effective resulting descriptor
     * @param reasons immutable set of reported losses
     */
    public record Resolution(RhiSamplerSpec requested, RhiSamplerSpec effective, Set<Reason> reasons) {
        /**
         * Requires both descriptors and copies the reason set.
         * @throws NullPointerException if either descriptor, the set or an element is null
         */
        public Resolution {
            Objects.requireNonNull(requested, "requested");
            Objects.requireNonNull(effective, "effective");
            reasons = Set.copyOf(reasons);
        }

        /**
         * Returns whether any degradation reason was recorded.
         */
        public boolean degraded() { return !reasons.isEmpty(); }
    }

    /**
     * Negotiates one sampled view against a capability snapshot. Applies permitted changes in
     * order: addressing, reduction, cubic mode/kernel, mip initialization, ordinary filtering,
     * anisotropy, bias and minimum LOD. A single request can require multiple permissions.
     * Comparison and custom border values are never replaced. Maximum LOD is not trimmed to
     * view length here; the minimum may be reduced. This operation neither allocates a sampler
     * nor probes actual image initialization, device affinity or budget availability.
     *
     * @param requested validated logical sampler request
     * @param chain caller-provided initialization classification for this view
     * @param viewLevels positive count of accessible view levels, not the underlying texture count
     * @param capabilities active-device and sampled-view capability snapshot
     * @param policy explicitly allowed losses
     * @return original and effective descriptors with all recorded reasons
     * @throws NullPointerException if a required reference is null
     * @throws IllegalArgumentException if comparison or custom border is unsupported, the view is
     *         empty, a required loss is forbidden, or the effective descriptor is invalid
     */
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

    /**
     * Replaces only mirror-clamp-to-edge with clamp-to-edge; leaves other axes unchanged.
     */
    private static RhiSamplerSpec.Address mirrorClampFallback(RhiSamplerSpec.Address address) {
        return address == RhiSamplerSpec.Address.MIRROR_CLAMP_TO_EDGE ? RhiSamplerSpec.Address.CLAMP_TO_EDGE : address;
    }

    /**
     * Records one encountered loss only when explicitly permitted.
     * @throws IllegalArgumentException if the policy forbids the loss
     */
    private static void require(Policy policy, EnumSet<Reason> reasons, Reason reason) {
        if (!policy.allowed().contains(reason))
            throw new IllegalArgumentException("Native sampler fallback not permitted: " + reason);
        reasons.add(reason);
    }
}
