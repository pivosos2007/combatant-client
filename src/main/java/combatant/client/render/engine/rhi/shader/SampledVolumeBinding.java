/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.textures.GpuSampler;

/**
 * Combined sampler3D binding borrowing a typed volume view and a sampler.
 * The view may expose one mip or a contiguous sampled mip range. Neither resource
 * is retained by this record; they must remain valid through GPU use. Construction
 * does not perform native binding, layout transitions or memory synchronization.
 *
 * @param binding nonnegative index in the pipeline's native resource namespace
 * @param view live view declared for sampled usage
 * @param sampler sampler compatible with the native backend and intended sampling
 */
public record SampledVolumeBinding(int binding,
                                   RhiVolumeView view,
                                   GpuSampler sampler) {
    /**
     * Checks the logical sampled-view contract. Native ownership, shader slot and
     * format compatibility are checked when the backend consumes the binding.
     *
     * @throws IllegalArgumentException if the index is negative, either reference is null,
     *                                  or the view does not have sampled usage
     * @throws IllegalStateException if the view references a closed volume
     */
    public SampledVolumeBinding {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (view == null || sampler == null) throw new IllegalArgumentException("view/sampler");
        view.requireValid();
        if (!view.descriptor().sampled()) {
            throw new IllegalArgumentException("Sampled volume binding requires a SAMPLED volume view");
        }
    }

    /**
     * Uses the volume's full sampled view, including every declared mip.
     *
     * @param binding nonnegative native binding index
     * @param volume live volume created for sampled usage
     * @param sampler sampler for the combined binding
     * @throws IllegalArgumentException if the volume is null or lacks sampled usage,
     *                                  the index is negative or the sampler is null
     * @throws IllegalStateException if the volume is closed
     */
    public SampledVolumeBinding(int binding, RhiStorageVolume volume, GpuSampler sampler) {
        this(binding, sampledView(volume), sampler);
    }

    /** Resolves the full sampled view after rejecting a missing backing volume. */
    private static RhiVolumeView sampledView(RhiStorageVolume volume) {
        if (volume == null) throw new IllegalArgumentException("volume");
        return volume.sampledView();
    }
}
