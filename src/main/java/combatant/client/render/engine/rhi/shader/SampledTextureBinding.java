/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * Combined sampled texture/sampler binding for native shader stages. Sampling uses
 * the supplied view's subresource range, not necessarily the complete texture.
 * This record borrows both resources without retaining them or establishing GPU
 * dependencies; the caller must keep them valid through GPU use.
 *
 * @param binding nonnegative index in the pipeline's native resource namespace
 * @param texture texture view to sample
 * @param sampler sampler supplying filtering and addressing state
 */
public record SampledTextureBinding(int binding,
                                    GpuTextureView texture,
                                    GpuSampler sampler) {
    /**
     * Validates the index and references only. The backend checks the native resource
     * types and pipeline slot when the binding is used; creation alone does not
     * establish device compatibility or liveness.
     *
     * @throws IllegalArgumentException if the index is negative or a reference is null
     */
    public SampledTextureBinding {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (texture == null || sampler == null) throw new IllegalArgumentException("texture/sampler");
    }
}
