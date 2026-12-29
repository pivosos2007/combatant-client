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

import java.util.Arrays;
import java.util.Objects;

/**
 * Per-pass cache of redundant uniform, sampler and mesh bindings shared by both backends.
 *
 * <p>The cache compares borrowed descriptors by value/identity exactly as RenderPearl expects and
 * suppresses repeated calls with the same binding. It does not validate resource liveness,
 * ranges, layout compatibility or device ownership, and it does not retain resources. Invalidate
 * it after a failed or interrupted pass setup before reusing the cache.</p>
 */
public final class RhiPassBindingCache {
    private static final int INITIAL_BINDINGS = 4;
    private String[] uniformNames = new String[INITIAL_BINDINGS];
    private GpuBufferSlice[] uniformSlices = new GpuBufferSlice[INITIAL_BINDINGS];
    private int uniformCount;
    private String[] samplerNames = new String[INITIAL_BINDINGS];
    private RhiSamplerBinding[] samplerBindings = new RhiSamplerBinding[INITIAL_BINDINGS];
    private int samplerCount;
    private @Nullable GpuBuffer vertexBuffer;
    private @Nullable GpuBuffer indexBuffer;
    private @Nullable IndexType indexType;

    /** Binds a uniform slice only when the same name/slice pair is not already cached. */
    public boolean bindUniform(RenderPass pass, String name, GpuBufferSlice slice) {
        for (int index = 0; index < uniformCount; index++) {
            if (Objects.equals(uniformNames[index], name)) {
                if (slice.equals(uniformSlices[index])) return false;
                pass.setUniform(name, slice);
                uniformSlices[index] = slice;
                return true;
            }
        }
        if (uniformCount == uniformNames.length) {
            int next = uniformNames.length * 2;
            uniformNames = Arrays.copyOf(uniformNames, next);
            uniformSlices = Arrays.copyOf(uniformSlices, next);
        }
        pass.setUniform(name, slice);
        uniformNames[uniformCount] = name;
        uniformSlices[uniformCount] = slice;
        uniformCount++;
        return true;
    }

    /** Binds a sampler/view pair only when the same name, view and sampler are not cached. */
    public boolean bindSampler(RenderPass pass, RhiSamplerBinding binding) {
        for (int index = 0; index < samplerCount; index++) {
            if (Objects.equals(samplerNames[index], binding.name())) {
                RhiSamplerBinding previous = samplerBindings[index];
                if (previous != null && previous.view() == binding.view()
                        && previous.sampler() == binding.sampler()) return false;
                pass.setUniform(binding.name(), binding.view(), binding.sampler());
                samplerBindings[index] = binding;
                return true;
            }
        }
        if (samplerCount == samplerNames.length) {
            int next = samplerNames.length * 2;
            samplerNames = Arrays.copyOf(samplerNames, next);
            samplerBindings = Arrays.copyOf(samplerBindings, next);
        }
        pass.setUniform(binding.name(), binding.view(), binding.sampler());
        samplerNames[samplerCount] = binding.name();
        samplerBindings[samplerCount] = binding;
        samplerCount++;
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
        for (int index = 0; index < uniformCount; index++) {
            uniformNames[index] = null;
            uniformSlices[index] = null;
        }
        uniformCount = 0;
        for (int index = 0; index < samplerCount; index++) {
            samplerNames[index] = null;
            samplerBindings[index] = null;
        }
        samplerCount = 0;
        vertexBuffer = null;
        indexBuffer = null;
        indexType = null;
    }
}
