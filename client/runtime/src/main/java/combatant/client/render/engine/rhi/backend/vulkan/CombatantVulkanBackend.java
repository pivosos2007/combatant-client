/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.vulkan;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.rhi.*;
import combatant.client.render.engine.rhi.backend.vulkan.msaa.VulkanMsaaControl;
import combatant.client.render.engine.rhi.backend.vulkan.state.VulkanPipelineStateBackend;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanPipelineVariants;
import combatant.client.render.engine.rhi.backend.vulkan.util.VulkanRenderStateBridge;
import combatant.client.render.engine.rhi.blit.Blaze3dTextureBlitter;
import combatant.client.render.engine.rhi.blit.TextureBlitter;
import combatant.client.render.engine.rhi.fullscreen.Blaze3dFullscreenBackend;
import combatant.client.render.engine.rhi.fullscreen.FullscreenBackend;
import combatant.client.render.engine.rhi.msaa.MsaaControl;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.upload.RhiTeardownBarrier;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.PatchDrawCommand;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.state.PipelineStateBackend;
import combatant.client.render.engine.rhi.upload.Blaze3dDynamicMeshBackend;
import combatant.client.render.engine.rhi.upload.Blaze3dPersistentMeshBackend;
import combatant.client.render.engine.rhi.upload.DynamicMeshBackend;
import combatant.client.render.engine.rhi.upload.DynamicMeshWrites;
import combatant.client.render.engine.rhi.upload.PersistentMeshBackend;
import combatant.client.render.engine.uniform.impl.MeshUniforms;
import combatant.client.util.logging.DebugLog;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Combatant RHI backend for Mojang's Vulkan renderer.
 */
public final class CombatantVulkanBackend implements CombatantRhi {
    // Until the framegraph declares exact cross-transport hazards, preserve the
    // dependency at native/ordinary boundaries on the same graphics queue.
    private static final RhiResourceBarrier NATIVE_BOUNDARY = new RhiResourceBarrier(
            RhiResourceBarrier.Stage.ALL, RhiResourceBarrier.Access.WRITE,
            RhiResourceBarrier.Stage.ALL, RhiResourceBarrier.Access.READ_WRITE, List.of(), List.of());
    private final RhiStats stats = new RhiStats();
    private final RhiTeardownBarrier teardown = new RhiTeardownBarrier();
    private final RenderResourceManager resources = new RenderResourceManager();
    private final Blaze3dDynamicMeshBackend dynamicMeshes = new Blaze3dDynamicMeshBackend(stats, resources);
    private final Blaze3dPersistentMeshBackend persistentMeshes = new Blaze3dPersistentMeshBackend(stats);
    private final Blaze3dFullscreenBackend fullscreen = new Blaze3dFullscreenBackend();
    private final Blaze3dTextureBlitter blitter = new Blaze3dTextureBlitter(stats);
    private final VulkanMsaaControl msaa = new VulkanMsaaControl();
    private final VulkanPipelineStateBackend pipelineState = new VulkanPipelineStateBackend(msaa);
    private final RenderPipelineRegistry pipelines = RenderPipelineRegistry.global();
    private final VulkanAdvancedShaderBackend advancedShaders = new VulkanAdvancedShaderBackend(stats);
    private final Matrix4f projectionScratch = new Matrix4f();
    private final Matrix4f modelViewScratch = new Matrix4f();
    private final IdentityHashMap<com.mojang.renderpearl.api.pipeline.RenderPipeline, Boolean> dynamicTransformsUse = new IdentityHashMap<>();

    public CombatantVulkanBackend() {
        VulkanRenderStateBridge.setVulkanBackendActive(true);
    }

    private static Optional<Vector4fc> clearColor(OptionalInt clearColor) {
        if (clearColor == null || clearColor.isEmpty()) return Optional.empty();
        int argb = clearColor.getAsInt();
        float a = ((argb >>> 24) & 0xFF) / 255.0f;
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        return Optional.of(new Vector4f(r, g, b, a));
    }

    private Matrix4f meshModelView(RhiDrawCommand command) {
        // This mesh was submitted from LevelRenderer's opaque boundary, outside the
        // usual WORLD rendering scope. The command carries its *complete* camera
        // view * entity pose and must not inherit mutable global model-view state.
        if (command != null && command.transform != null
                && combatant.client.render.engine.pipeline.entity.RigRenderPipelines.isPlayerGpuPipeline(command.pipeline)) {
            return modelViewScratch.set(command.transform);
        }
        if (RenderState.rendering3D) {
            return modelViewScratch.set(RenderSystem.getModelViewStack());
        }
        if (command != null && command.transform != null) {
            return modelViewScratch.set(command.transform);
        }
        return modelViewScratch.identity();
    }

    @Override
    public DynamicMeshBackend dynamicMeshes() {
        return dynamicMeshes;
    }

    @Override
    public PersistentMeshBackend persistentMeshes() {
        return persistentMeshes;
    }

    @Override
    public FullscreenBackend fullscreen() {
        return fullscreen;
    }

    @Override
    public TextureBlitter textureBlitter() {
        return blitter;
    }

    @Override
    public MsaaControl msaa() {
        return msaa;
    }

    @Override
    public PipelineStateBackend pipelineState() {
        return pipelineState;
    }

    @Override
    public RhiStats stats() {
        return stats;
    }

    @Override
    public RenderPipelineRegistry pipelines() {
        return pipelines;
    }

    @Override
    public RenderResourceManager resources() {
        teardown.observeIfUnbound();
        return resources;
    }

    @Override
    public AdvancedShaderBackend advancedShaders() {
        return advancedShaders;
    }

    @Override
    public void beginFrame(long frameId) {
        teardown.beginFrame();
        stats.beginFrame(frameId);
        // Seal a skipped frame before resource pools transition to the new frame.
        dynamicMeshes.beginFrame(frameId);
        resources.beginFrame();
    }

    @Override
    public void endRenderSubmission() {
        dynamicMeshes.endSubmission();
    }

    @Override
    public void framePresented() {
        dynamicMeshes.framePresented();
        resources.onFramePresented();
    }

    @Override
    public void drawMeshes(List<? extends RhiGraphicsCommand> commands) {
        if (commands == null || commands.isEmpty()) return;
        // Dynamic meshes are written through open mappings; publish them before any draw reads the arenas.
        DynamicMeshWrites.flushPending();
        try {
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            int cursor = 0;
            while (cursor < commands.size()) {
                RhiGraphicsCommand next = commands.get(cursor);
                if (next == null) { cursor++; continue; }
                if (next instanceof PatchDrawCommand nativeDraw) {
                    nativeDraw.requireOrderedDirect();
                    if (nativeDraw.mesh().indexCount() > 0) {
                        advancedShaders.barrier(NATIVE_BOUNDARY);
                        try {
                            advancedShaders.drawPatches(nativeDraw);
                        } finally {
                            advancedShaders.barrier(NATIVE_BOUNDARY);
                        }
                    }
                    cursor++;
                    continue;
                }
                if (!(next instanceof RhiDrawCommand first))
                    throw new IllegalArgumentException("Unknown graphics command: " + next.getClass().getName());
                if (!drawable(first)) { cursor++; continue; }
                int end = cursor + 1;
                while (end < commands.size() && commands.get(end) instanceof RhiDrawCommand ordinary
                        && sharesRenderPass(first, ordinary)) end++;
                drawPass(encoder, commands, cursor, end);
                cursor = end;
            }
        } finally {
            closeMeshes(commands);
        }
    }

    private static void closeMeshes(List<? extends RhiGraphicsCommand> commands) {
        for (RhiGraphicsCommand command : commands) {
            if (command != null && command.mesh() != null) command.mesh().close();
        }
    }

    private void drawPass(CommandEncoder encoder, List<? extends RhiGraphicsCommand> commands, int start, int end) {
        RhiDrawCommand first = (RhiDrawCommand) commands.get(start);
        stats.renderPass(first.colorAttachments, first.depthAttachment);
        try (RenderPass pass = createPass(encoder, first.label, first.colorAttachments, first.depthAttachment, first.clearDepth)) {
            RenderSystem.bindDefaultUniforms(pass);
            PassBindingCache bindings = new PassBindingCache();
            com.mojang.renderpearl.api.pipeline.RenderPipeline activePipeline = null;
            for (int i = start; i < end; i++) {
                RhiDrawCommand command = (RhiDrawCommand) commands.get(i);
                boolean bindPipeline = command.pipeline != activePipeline;
                try {
                    drawInPass(pass, command, bindPipeline, bindings);
                    activePipeline = command.pipeline;
                } catch (VulkanPipelineVariants.VariantUnavailableException unavailable) {
                    // A pipeline without a base snapshot cannot be bound in a multisampled pass. Skip only
                    // this draw: letting the exception escape drops every remaining command in the batch,
                    // which blanks whole HUD layers for the frame.
                    DebugLog.errorOnChange("vulkan.pipeline.variant.unavailable",
                            unavailable.getMessage(),
                            "[Vulkan/RHI] skipped draw without multisampled pipeline variant: {}",
                            unavailable.getMessage());
                }
            }
        }
    }

    private void drawInPass(RenderPass pass,
                            RhiDrawCommand command,
                            boolean bindPipeline,
                            PassBindingCache bindings) {
        command.requireLiveTables(advancedShaders);
        command.mesh.validateForDraw(command.label);
        {
            boolean pushMv = command.transform != null;
            float previousLineWidth = RenderState.lineWidth;
            try {
                RenderState.lineWidth = command.lineWidth > 0.0f ? command.lineWidth : previousLineWidth;
                if (pushMv) RenderSystem.getModelViewStack().pushMatrix();
                if (command.transform != null) RenderSystem.getModelViewStack().mul(command.transform);

                RenderPipelineSpec resolvedSpec = command.pipelineSpec != null
                        ? command.pipelineSpec : pipelines.require(command.pipeline);
                GpuBufferSlice meshData = null;
                if (requiresMeshData(resolvedSpec)) {
                    MeshUniforms.update(MeshRenderer.copyProjection(projectionScratch), meshModelView(command),
                            command.colorAttachment.getWidth(0), command.colorAttachment.getHeight(0));
                    meshData = MeshUniforms.get();
                }
                GpuBufferSlice uiBatch = null;
                if (requiresUiBatch(resolvedSpec) && !command.hasUniform("UIBatch")) {
                    ViewportContext viewport = ViewportContext.current();
                    UIBatchUniforms.update(
                            viewport != null ? viewport.framebufferWidth() : command.colorAttachment.getWidth(0),
                            viewport != null ? viewport.framebufferHeight() : command.colorAttachment.getHeight(0));
                    uiBatch = UIBatchUniforms.get();
                }
                GpuBufferSlice dynamicTransforms = RhiDrawSupport.pipelineUsesDynamicTransforms(dynamicTransformsUse, command.pipeline)
                        && !command.hasUniform("DynamicTransforms")
                        ? RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy())
                        : null;

                // Pipeline spec was resolved before uniform setup above.
                if (bindPipeline) pass.setPipeline(RenderSystem.getCompiledPipeline(command.pipeline));
                int uniformBinds = 0;
                int samplerBinds = 0;
                if (meshData != null && bindings.bindUniform(pass, "MeshData", meshData)) uniformBinds++;
                if (uiBatch != null && bindings.bindUniform(pass, "UIBatch", uiBatch)) uniformBinds++;
                if (dynamicTransforms != null && bindings.bindUniform(pass, "DynamicTransforms", dynamicTransforms)) uniformBinds++;
                for (RhiUniformBinding uniform : command.uniforms) {
                    if (bindings.bindUniform(pass, uniform.name(), uniform.slice())) uniformBinds++;
                }
                for (RhiSamplerBinding sampler : command.samplers) {
                    if (bindings.bindSampler(pass, sampler)) samplerBinds++;
                }
                bindings.bindMesh(pass, command.mesh);
                stats.pipelineUse(
                        command.pipeline,
                        command.pipelineSpec,
                        uniformBinds,
                        samplerBinds,
                        bindPipeline
                );
                NativeDrawScissor clip = commandScissor(command);
                if (clip == null) {
                    command.mesh.drawIndexed(pass, command.label, command.instanceCount);
                    stats.drawCall();
                } else if (!clip.empty()) {
                    applyCommandScissor(pass, clip, command);
                    try {
                        command.mesh.drawIndexed(pass, command.label, command.instanceCount);
                        stats.drawCall();
                    } finally {
                        restorePassScissor(pass, command);
                    }
                }
            } finally {
                RenderState.lineWidth = previousLineWidth;
                if (pushMv) RenderSystem.getModelViewStack().popMatrix();
            }
        }
    }

    private static NativeDrawScissor commandScissor(RhiDrawCommand command) {
        return command == null || command.scissor == null ? null
                : command.scissor.intersectTarget(command.colorAttachment.getWidth(0), command.colorAttachment.getHeight(0));
    }

    private static void applyCommandScissor(RenderPass pass, NativeDrawScissor clip, RhiDrawCommand command) {
        pass.enableScissor(clip.x(), clip.glY(command.colorAttachment.getHeight(0)), clip.width(), clip.height());
    }

    private static void restorePassScissor(RenderPass pass, RhiDrawCommand command) {
        int width = command.colorAttachment.getWidth(0);
        int height = command.colorAttachment.getHeight(0);
        if (!GlobalScissorState.applyTo(pass, new RenderPass.RenderArea(0, 0, width, height))) {
            pass.disableScissor();
        }
    }

    private static boolean drawable(RhiDrawCommand command) {
        return command != null && command.mesh != null && command.mesh.indexCount() > 0;
    }

    private static boolean sharesRenderPass(RhiDrawCommand first, RhiDrawCommand next) {
        if (!drawable(next)) return false;
        return RenderPassCompatibility.canContinue(
                first.colorAttachments, first.depthAttachment,
                next.colorAttachments, next.depthAttachment,
                next.clearDepth.isPresent()
        );
    }

    private static boolean requiresMeshData(RenderPipelineSpec pipeline) {
        return pipeline != null && pipeline.metadata().requiresUniform("MeshData");
    }

    private static boolean requiresUiBatch(RenderPipelineSpec pipeline) {
        return pipeline != null && pipeline.metadata().requiresUniform("UIBatch");
    }

    /** Avoids descriptor/buffer setter churn inside one compatible Vulkan dynamic-rendering scope. */
    private static final class PassBindingCache {
        private final Map<String, GpuBufferSlice> uniforms = new HashMap<>();
        private final Map<String, RhiSamplerBinding> samplers = new HashMap<>();
        private com.mojang.renderpearl.api.buffers.GpuBuffer vertexBuffer;
        private com.mojang.renderpearl.api.buffers.GpuBuffer indexBuffer;
        private com.mojang.renderpearl.api.pipeline.IndexType indexType;

        boolean bindUniform(RenderPass pass, String name, GpuBufferSlice slice) {
            if (slice.equals(uniforms.get(name))) return false;
            pass.setUniform(name, slice);
            uniforms.put(name, slice);
            return true;
        }

        boolean bindSampler(RenderPass pass, RhiSamplerBinding binding) {
            RhiSamplerBinding previous = samplers.get(binding.name());
            if (previous != null && previous.view() == binding.view()
                    && previous.sampler() == binding.sampler()) return false;
            pass.setUniform(binding.name(), binding.view(), binding.sampler());
            samplers.put(binding.name(), binding);
            return true;
        }

        void bindMesh(RenderPass pass, GpuMeshHandle mesh) {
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
    }

    @Override
    public void drawFullscreen(FullscreenDrawCommand command) {
        {
            fullscreen.ensureInitialized();
            // Fullscreen vertices are in clip space. Bind identity projection and model-view transforms,
            // including when the shader declares MeshData, rather than inheriting world transforms.
            MeshUniforms.update(
                    projectionScratch.identity(),
                    modelViewScratch.identity(),
                    command.colorAttachment != null ? command.colorAttachment.getWidth(0) : 1.0f,
                    command.colorAttachment != null ? command.colorAttachment.getHeight(0) : 1.0f
            );
            GpuBufferSlice meshData = MeshUniforms.get();

            RenderPassDescriptor.Builder descriptor = RenderPassDescriptor.builder(() -> command.label)
                    .withColorAttachment(command.colorAttachment, clearColor(command.clearColor))
                    .withRenderArea(new RenderPass.RenderArea(
                            0, 0, command.colorAttachment.getWidth(0), command.colorAttachment.getHeight(0)
                    ));
            if (command.depthAttachment != null) {
                descriptor.withDepthAttachment(command.depthAttachment, command.clearDepth);
            }
            stats.renderPass(command.colorAttachment, command.depthAttachment);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(descriptor.build())) {
                RenderSystem.bindDefaultUniforms(pass);
                if (command.pipelineSpec == null) pipelines.require(command.pipeline);
                stats.pipelineUse(command.pipeline, command.pipelineSpec,
                        command.uniforms.size() + 1, command.samplers.size(), true);
                pass.setPipeline(RenderSystem.getCompiledPipeline(command.pipeline));
                pass.setUniform("MeshData", meshData);
                for (RhiUniformBinding uniform : command.uniforms) {
                    pass.setUniform(uniform.name(), uniform.slice());
                }
                for (RhiSamplerBinding sampler : command.samplers) {
                    pass.setUniform(sampler.name(), sampler.view(), sampler.sampler());
                }
                GpuMeshHandle quad = fullscreen.quad();
                pass.setVertexBuffer(0, quad.vertexBuffer().slice());
                pass.setIndexBuffer(quad.indexBuffer(), quad.indexType());
                quad.drawIndexed(pass, command.label + " fullscreen quad");
                stats.drawCall();
                stats.fullscreenPass();
            }
        }
    }

    private RenderPass createPass(CommandEncoder encoder,
                                  String label,
                                  List<RhiColorAttachment> colors,
                                  com.mojang.renderpearl.api.textures.GpuTextureView depth,
                                  OptionalDouble clearDepth) {
        RenderPassDescriptor.Builder descriptor = RenderPassDescriptor.builder(() -> label);
        int width = -1;
        int height = -1;
        for (RhiColorAttachment color : colors) {
            if (color.isUnused()) {
                descriptor.withUnusedColorAttachment();
                continue;
            }

            int attachmentWidth = color.view().getWidth(0);
            int attachmentHeight = color.view().getHeight(0);
            if (width < 0) {
                width = attachmentWidth;
                height = attachmentHeight;
            } else if (attachmentWidth != width || attachmentHeight != height) {
                throw new IllegalArgumentException(
                        "Render pass color attachment dimensions differ: expected=" + width + "x" + height
                                + " actual=" + attachmentWidth + "x" + attachmentHeight
                );
            }
            descriptor.withColorAttachment(color.view(), clearColor(color.clearColor()));
        }

        if (depth != null) {
            int depthWidth = depth.getWidth(0);
            int depthHeight = depth.getHeight(0);
            if (width < 0) {
                width = depthWidth;
                height = depthHeight;
            } else if (depthWidth != width || depthHeight != height) {
                throw new IllegalArgumentException(
                        "Render pass depth attachment dimensions differ: expected=" + width + "x" + height
                                + " actual=" + depthWidth + "x" + depthHeight
                );
            }
            descriptor.withDepthAttachment(depth, clearDepth);
        }

        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Render pass requires at least one non-empty attachment: " + label);
        }
        descriptor.withRenderArea(new RenderPass.RenderArea(0, 0, width, height));
        return encoder.createRenderPass(descriptor.build());
    }

    @Override
    public void prepareForClose() {
        teardown.prepare();
    }

    @Override
    public void close() {
        prepareForClose();
        try {
            RhiDrawSupport.runAllIsolated("vulkan-backend",
                    RhiDrawSupport.step("advancedShaders", advancedShaders::close),
                    RhiDrawSupport.step("persistentMeshes", persistentMeshes::close),
                    RhiDrawSupport.step("dynamicMeshes", dynamicMeshes::close),
                    RhiDrawSupport.step("fullscreen", fullscreen::close),
                    RhiDrawSupport.step("resources", resources::close)
            );
        } finally {
            VulkanRenderStateBridge.setVulkanBackendActive(false);
        }
    }
}
