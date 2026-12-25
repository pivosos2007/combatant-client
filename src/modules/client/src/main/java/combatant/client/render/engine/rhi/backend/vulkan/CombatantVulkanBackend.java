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
import combatant.client.render.engine.rhi.backend.RhiDrawBatchPlanner;
import combatant.client.render.engine.rhi.backend.RhiDrawBindingPlan;
import combatant.client.render.engine.rhi.backend.RhiPassAttachmentPlan;
import combatant.client.render.engine.rhi.backend.RhiPassBindingCache;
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
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.scissor.RhiScissorPlan;
import combatant.client.render.engine.rhi.state.PipelineStateBackend;
import combatant.client.render.engine.rhi.upload.Blaze3dDynamicMeshBackend;
import combatant.client.render.engine.rhi.upload.Blaze3dPersistentMeshBackend;
import combatant.client.render.engine.rhi.upload.DynamicMeshBackend;
import combatant.client.render.engine.rhi.upload.DynamicMeshWrites;
import combatant.client.render.engine.rhi.upload.PersistentMeshBackend;
import combatant.client.render.engine.uniform.impl.MeshUniforms;
import combatant.client.util.logging.DebugLog;
import combatant.client.render.engine.uniform.impl.UIBatchUniforms;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.OptionalDouble;
import org.joml.Matrix4f;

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
    private final IdentityHashMap<com.mojang.blaze3d.pipeline.RenderPipeline, Boolean> dynamicTransformsUse = new IdentityHashMap<>();
    private final RhiPassBindingCache passBindings = new RhiPassBindingCache();

    public CombatantVulkanBackend() {
        VulkanRenderStateBridge.setVulkanBackendActive(true);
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
                if (!RhiDrawBatchPlanner.drawable(first.mesh)) { cursor++; continue; }
                int end = cursor + 1;
                while (end < commands.size() && commands.get(end) instanceof RhiDrawCommand ordinary
                        && RhiDrawBatchPlanner.sharesRenderPass(first.colorAttachments, first.depthAttachment,
                                ordinary.mesh, ordinary.colorAttachments, ordinary.depthAttachment,
                                ordinary.clearDepth.isPresent())) end++;
                drawPass(encoder, commands, cursor, end);
                cursor = end;
            }
        } finally {
            RhiDrawSupport.closeMeshes(commands);
        }
    }

    private void drawPass(CommandEncoder encoder, List<? extends RhiGraphicsCommand> commands, int start, int end) {
        RhiDrawCommand first = (RhiDrawCommand) commands.get(start);
        stats.renderPass(first.colorAttachments, first.depthAttachment);
        try (RenderPass pass = createPass(encoder, first.label, first.colorAttachments, first.depthAttachment, first.clearDepth)) {
            RenderSystem.bindDefaultUniforms(pass);
            RhiPassBindingCache bindings = passBindings;
            bindings.invalidate();
            com.mojang.blaze3d.pipeline.RenderPipeline activePipeline = null;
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
        } finally {
            passBindings.invalidate();
        }
    }

    private void drawInPass(RenderPass pass,
                            RhiDrawCommand command,
                            boolean bindPipeline,
                            RhiPassBindingCache bindings) {
        command.requireLiveTables(advancedShaders);
        {
            boolean pushMv = command.transform != null;
            float previousLineWidth = RenderState.lineWidth;
            try {
                RenderState.lineWidth = command.lineWidth > 0.0f ? command.lineWidth : previousLineWidth;
                if (pushMv) RenderSystem.getModelViewStack().pushMatrix();
                if (command.transform != null) RenderSystem.getModelViewStack().mul(command.transform);

                RenderPipelineSpec resolvedSpec = command.pipelineSpec != null
                        ? command.pipelineSpec : pipelines.require(command.pipeline);
                int reqMask = RhiDrawBindingPlan.resolveMask(resolvedSpec.metadata(), command.pipeline,
                        command.hasUniform("UIBatch"), command.hasUniform("DynamicTransforms"), dynamicTransformsUse);
                GpuBufferSlice meshData = null;
                if ((reqMask & RhiDrawBindingPlan.MESH_DATA) != 0) {
                    MeshUniforms.update(MeshRenderer.copyProjection(projectionScratch), meshModelView(command),
                            command.colorAttachment.getWidth(0), command.colorAttachment.getHeight(0));
                    meshData = MeshUniforms.get();
                }
                GpuBufferSlice uiBatch = null;
                if ((reqMask & RhiDrawBindingPlan.UI_BATCH) != 0) {
                    ViewportContext viewport = ViewportContext.current();
                    UIBatchUniforms.update(
                            viewport != null ? viewport.framebufferWidth() : command.colorAttachment.getWidth(0),
                            viewport != null ? viewport.framebufferHeight() : command.colorAttachment.getHeight(0));
                    uiBatch = UIBatchUniforms.get();
                }
                GpuBufferSlice dynamicTransforms = (reqMask & RhiDrawBindingPlan.DYNAMIC_TRANSFORMS) != 0
                        ? RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy())
                        : null;

                // Pipeline spec was resolved before uniform setup above.
                if (bindPipeline) pass.setPipeline(RenderSystem.getCompiledPipeline(command.pipeline, pass.activeSubpass()));
                int uniformBinds = 0;
                int samplerBinds = 0;
                if (meshData != null && bindings.bindUniform(pass, "MeshData", meshData)) uniformBinds++;
                if (uiBatch != null && bindings.bindUniform(pass, "UIBatch", uiBatch)) uniformBinds++;
                if (dynamicTransforms != null && bindings.bindUniform(pass, "DynamicTransforms", dynamicTransforms)) uniformBinds++;
                for (int i = 0, count = command.uniforms.size(); i < count; i++) {
                    RhiUniformBinding uniform = command.uniforms.get(i);
                    if (bindings.bindUniform(pass, uniform.name(), uniform.slice())) uniformBinds++;
                }
                for (int i = 0, count = command.samplers.size(); i < count; i++) {
                    RhiSamplerBinding sampler = command.samplers.get(i);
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
                int targetWidth = command.colorAttachment.getWidth(0);
                int targetHeight = command.colorAttachment.getHeight(0);
                NativeDrawScissor clip = RhiScissorPlan.effective(command.scissor, targetWidth, targetHeight);
                if (clip == null) {
                    command.mesh.drawIndexed(pass, command.label, command.instanceCount);
                    stats.drawCall();
                } else if (!clip.empty()) {
                    RhiScissorPlan.apply(pass, clip, targetHeight);
                    try {
                        command.mesh.drawIndexed(pass, command.label, command.instanceCount);
                        stats.drawCall();
                    } finally {
                        RhiScissorPlan.restore(pass, targetWidth, targetHeight);
                    }
                }
            } finally {
                RenderState.lineWidth = previousLineWidth;
                if (pushMv) RenderSystem.getModelViewStack().popMatrix();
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

            RhiPassAttachmentPlan attachmentPlan = RhiPassAttachmentPlan.validate(command.label,
                    List.of(new RhiColorAttachment(command.colorAttachment, command.clearColor)),
                    command.depthAttachment, command.clearDepth);
            RenderPassDescriptor descriptor = attachmentPlan.build(() -> command.label);
            stats.renderPass(command.colorAttachment, command.depthAttachment);
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(descriptor)) {
                RenderSystem.bindDefaultUniforms(pass);
                if (command.pipelineSpec == null) pipelines.require(command.pipeline);
                stats.pipelineUse(command.pipeline, command.pipelineSpec,
                        command.uniforms.size() + 1, command.samplers.size(), true);
                pass.setPipeline(RenderSystem.getCompiledPipeline(command.pipeline, pass.activeSubpass()));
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
        RhiPassAttachmentPlan plan = RhiPassAttachmentPlan.validate(label, colors, depth, clearDepth);
        return encoder.createRenderPass(plan.build(() -> label));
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
