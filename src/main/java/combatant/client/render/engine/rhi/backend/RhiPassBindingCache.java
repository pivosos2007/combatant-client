/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.IndexType;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-pass cache of redundant uniform, sampler and mesh bindings shared by both backends.
 *
 * <p>The cache compares borrowed descriptors by value/identity exactly as RenderPearl expects and
 * suppresses repeated calls with the same binding. It does not validate resource liveness,
 * ranges, layout compatibility or device ownership, and it does not retain resources. Invalidate
 * it after a failed or interrupted pass setup before reusing the cache.</p>
 */
public final class RhiPassBindingCache {
    private final Map<String, GpuBufferSlice> uniforms = new HashMap<>(8);
    private final Map<String, RhiSamplerBinding> samplers = new HashMap<>(8);
    private @Nullable GpuBuffer vertexBuffer;
    private @Nullable GpuBuffer indexBuffer;
    private @Nullable IndexType indexType;

    /** Binds a uniform slice only when the same name/slice pair is not already cached. */
    public boolean bindUniform(RenderPass pass, String name, GpuBufferSlice slice) {
        if (slice.equals(uniforms.get(name))) return false;
        pass.setUniform(name, slice);
        uniforms.put(name, slice);
        return true;
    }

    /** Binds a sampler/view pair only when the same name, view and sampler are not cached. */
    public boolean bindSampler(RenderPass pass, RhiSamplerBinding binding) {
        RhiSamplerBinding previous = samplers.get(binding.name());
        if (previous != null && previous.view() == binding.view()
                && previous.sampler() == binding.sampler()) return false;
        pass.setUniform(binding.name(), binding.view(), binding.sampler());
        samplers.put(binding.name(), binding);
        return true;
    }

    /** Binds vertex and index streams only when buffer identity or index type changed. */
    public void bindMesh(RenderPass pass, GpuMeshHandle mesh) {
        if (vertexBuffer != mesh.vertexBuffer()) {
            pass.setVertexBuffer(0, mesh.vertexBuffer().slice());
            vertexBuffer = mesh.vertexBuffer();
        }
        if (indexBuffer != mesh.indexBuffer() || indexType != mesh.indexType()) {
            pass.setIndexBuffer(mesh.indexBuffer(), mesh.indexType());
            indexBuffer = mesh.indexBuffer();
            indexType = mesh.indexType();
        }
    }

    /** Clears all cached comparisons after a failed call or when pass bindings may have reset. */
    public void invalidate() {
        uniforms.clear();
        samplers.clear();
        vertexBuffer = null;
        indexBuffer = null;
        indexType = null;
    }
}
