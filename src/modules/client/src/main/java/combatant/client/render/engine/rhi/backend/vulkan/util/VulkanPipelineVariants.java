/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.backend.vulkan.util;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPipeline;
import combatant.client.util.logging.DebugLog;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Vulkan 26.3 compiles a frontend RenderPipeline once, but multisampling is a property of
 * the active native render pass. Resolve sample-count variants only
 * when VulkanRenderPass.setPipeline is called, without mutating Minecraft's cached pipeline.
 *
 * <p>PipelineBuilder closes its temporary SPIR-V modules after the first compilation.
 * We therefore snapshot the module bytes, rather than keeping a CreateInfo containing
 * closed modules. The snapshot is released with the owning VulkanRenderPipeline.</p>
 */
public final class VulkanPipelineVariants {
    private static final Map<VulkanRenderPipeline, Entry> ENTRIES = new IdentityHashMap<>();
    private static final ThreadLocal<Boolean> VARIANT_COMPILATION = ThreadLocal.withInitial(() -> false);

    private VulkanPipelineVariants() {
    }

    public static boolean compilingVariant() {
        return VARIANT_COMPILATION.get();
    }

    /**
     * Called only after a successful base VulkanRenderPipeline.compile. Pipelines compiled while the
     * backend bridge is inactive are snapshotted too: a later multisampled pass still needs their
     * CreateInfo, and the snapshot is released with the owning pipeline.
     */
    public static synchronized void registerBase(VulkanRenderPipeline base, CompiledRenderPipeline.CreateInfo info) {
        if (base == null || info == null || compilingVariant()) return;
        List<SavedShader> shaders = new ArrayList<>(info.shaders().size());
        for (SpvModule shader : info.shaders()) {
            ByteBuffer bytes = shader.spv().duplicate();
            byte[] copy = new byte[bytes.remaining()];
            bytes.get(copy);
            shaders.add(new SavedShader(shader.name(), shader.entryPoint(), shader.type(), copy));
        }
        ENTRIES.put(base, new Entry(info, List.copyOf(shaders)));
    }

    /** Called before a base pipeline is closed; variants use the same deferred GPU destruction. */
    public static synchronized void release(VulkanRenderPipeline base) {
        Entry entry = ENTRIES.remove(base);
        if (entry == null) return;
        for (VulkanRenderPipeline variant : entry.variants.values()) {
            variant.close();
        }
        entry.variants.clear();
    }

    public static synchronized BackendRenderPipeline select(BackendRenderPipeline original) {
        if (!(original instanceof VulkanRenderPipeline base)
                || !VulkanRenderStateBridge.vulkanBackendActive()) return original;
        Entry entry = ENTRIES.get(base);
        int samples = VulkanRenderStateBridge.currentRenderPassSamples();
        if (samples == 1) return original;
        if (entry == null) throw new VariantUnavailableException("No base pipeline snapshot for " + samples + "x MSAA");
        VulkanRenderPipeline cached = entry.variants.get(samples);
        if (cached != null && !cached.isClosed()) return cached;

        // No fallthrough to a single-sampled pipeline while a multisampled render pass is open:
        // Vulkan requires rasterizationSamples and attachment count/formats to be compatible.
        VARIANT_COMPILATION.set(true);
        try {
            List<SpvModule> shaders = new ArrayList<>(entry.shaders.size());
            for (SavedShader saved : entry.shaders) shaders.add(saved.restore());
            CompiledRenderPipeline.CreateInfo source = entry.createInfo;
            CompiledRenderPipeline.CreateInfo variantInfo = new CompiledRenderPipeline.CreateInfo(
                    source.name(), shaders, source.vertexBuffers(), source.attribBindings(),
                    source.uniforms(), source.pushConstantsSize(), source.depthStencilState(),
                    source.polygonMode(), source.cull(), source.colorTargetStates(), source.primitiveTopology(),
                    source.subpass());
            VulkanRenderPipeline variant = VulkanRenderPipeline.compile(base.device(), variantInfo);
            entry.variants.put(samples, variant);
            return variant;
        } catch (RuntimeException error) {
            VulkanRenderStateBridge.disableMsaaAfterFailure("pipeline " + entry.createInfo.name(), error);
            DebugLog.error("[Vulkan/RHI] incompatible " + samples + "x MSAA pipeline " + entry.createInfo.name(), error);
            throw error; // Never bind a pipeline with incompatible sample counts.
        } finally {
            VARIANT_COMPILATION.remove();
        }
    }

    /** A multisampled pass cannot bind this pipeline; callers may skip the draw and keep the batch. */
    public static final class VariantUnavailableException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        VariantUnavailableException(String message) {
            super(message);
        }
    }

    private record SavedShader(String name, String entryPoint, ShaderType type, byte[] binary) {
        SpvModule restore() {
            ByteBuffer copy = ByteBuffer.allocateDirect(binary.length).order(ByteOrder.nativeOrder());
            copy.put(binary).flip();
            return new SpvModule() {
                @Override public void close() { }
                @Override public String name() { return name; }
                @Override public ByteBuffer spv() { return copy.duplicate(); }
                @Override public ShaderType type() { return type; }
                @Override public String entryPoint() { return entryPoint; }
                @Override public Reflection reflect() { throw new UnsupportedOperationException("Vulkan variants use already-reflected shader interfaces"); }
                @Override public Reflection getReflectionInfoIfAvailable() { return null; }
            };
        }
    }

    private static final class Entry {
        final CompiledRenderPipeline.CreateInfo createInfo;
        final List<SavedShader> shaders;
        final Map<Integer, VulkanRenderPipeline> variants = new HashMap<>();

        Entry(CompiledRenderPipeline.CreateInfo createInfo, List<SavedShader> shaders) {
            this.createInfo = createInfo;
            this.shaders = shaders;
        }
    }
}
