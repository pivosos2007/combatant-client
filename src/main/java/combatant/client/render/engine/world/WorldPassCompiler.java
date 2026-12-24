/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.policy.DepthProvider;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.EntityDepthLayer;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.pipeline.DepthPolicy;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.util.logging.DebugLog;

import java.util.List;
import java.util.ArrayList;
import java.util.function.Predicate;

public final class WorldPassCompiler {
    private final WorldRenderStats stats = new WorldRenderStats();

    private static DepthPolicy effectiveDepthPolicy(Renderer3D.DepthMode mode, RenderPipelineSpec spec) {
        if (mode == Renderer3D.DepthMode.NONE) return DepthPolicy.NONE;
        if (mode == Renderer3D.DepthMode.PRE_DEPTH) return DepthPolicy.PRE_TRANSLUCENT;
        if (mode == Renderer3D.DepthMode.ENTITY_ONLY) return DepthPolicy.CUSTOM;
        return spec != null ? spec.depthPolicy() : DepthPolicy.MAIN_FRAMEBUFFER;
    }

    public void beginFrame(long frameId) {
        stats.beginFrame(frameId);
    }

    public WorldRenderStatsSnapshot statsSnapshot() {
        return stats.snapshot();
    }

    public void submit(WorldCommandBuffer buffer, @Nullable RenderTarget framebuffer, @Nullable PoseStack matrices) {
        submit(buffer, framebuffer, matrices, false);
    }

    public boolean submitOpaque(WorldCommandBuffer buffer, RenderTarget framebuffer) {
        return framebuffer != null && submit(buffer, framebuffer, null, true);
    }

    private boolean submit(WorldCommandBuffer buffer, @Nullable RenderTarget framebuffer,
                        @Nullable PoseStack matrices, boolean opaque) {
        if (buffer == null || buffer.size() == 0) return false;
        RenderFrameContext ctx = CombatantRenderSystem.ensureFrameContext();
        RenderTarget target = framebuffer != null
                ? framebuffer
                : (ctx.framebuffer() != null ? ctx.framebuffer().mainFramebuffer() : null);
        if (target == null) return false;

        GpuTextureView colorView = target.getColorTextureView();
        if (colorView == null) return false;
        if (opaque && (target.getDepthTextureView() == null
                || samples(target.getDepthTextureView()) != samples(colorView))) return false;

        Matrix4f transform = matrices != null ? matrices.last().pose() : null;
        Minecraft mc = Minecraft.getInstance();
        List<WorldDrawCommand> commands = buffer.commands();
        List<RhiDrawCommand> compiled = new ArrayList<>(commands.size());
        try {
            for (WorldDrawCommand command : commands) {
                stats.recordedCommand();
                RhiDrawCommand draw = compileOne(ctx, mc, target, colorView, transform, command, opaque);
                if (draw != null) compiled.add(draw);
            }
            CombatantRenderSystem.rhi().drawMeshes(compiled);
            return !compiled.isEmpty();
        } finally {
            // Arena-backed handles are non-owning; temporary emergency handles are idempotently released.
            // This also covers commands after a backend exception before their pass was opened.
            for (RhiDrawCommand draw : compiled) draw.mesh.close();
            buffer.clearAfterSubmit();
        }
    }

    /**
     * Submit only commands eligible for the current physical world pass. Commands
     * assigned to later passes remain in the same buffer with their mesh ownership
     * intact; nothing is re-recorded or dropped.
     */
    public void submitMatching(WorldCommandBuffer buffer, @Nullable RenderTarget framebuffer,
                               @Nullable PoseStack matrices, Predicate<WorldDrawCommand> selected) {
        if (buffer == null || buffer.size() == 0 || selected == null) return;
        List<WorldDrawCommand> deferred = deferUnselected(buffer.commands(), selected);
        try {
            submit(buffer, framebuffer, matrices);
        } finally {
            // submit() consumes only the selected batch. Keep deferred GPU/CPU mesh
            // objects alive until the post-translucent phase submits them.
            buffer.commands().addAll(deferred);
        }
    }

    static List<WorldDrawCommand> deferUnselected(List<WorldDrawCommand> commands,
                                                  Predicate<WorldDrawCommand> selected) {
        List<WorldDrawCommand> deferred = new ArrayList<>();
        // The batcher uses an ArrayList. removeIf compacts it once instead of shifting
        // the remaining commands for every removal.
        commands.removeIf(command -> {
            if (selected.test(command)) return false;
            deferred.add(command);
            return true;
        });
        return deferred;
    }

    private @Nullable RhiDrawCommand compileOne(RenderFrameContext ctx,
                           @Nullable Minecraft mc,
                           RenderTarget framebuffer,
                           GpuTextureView colorView,
                           @Nullable Matrix4f transform,
                           WorldDrawCommand command, boolean opaque) {
        MeshBuilder mesh = command.mesh();
        if (mesh == null) {
            stats.skippedEmptyCommand();
            return null;
        }
        if (mesh.isBuilding()) mesh.end();
        if (mesh.getIndicesCount() <= 0) {
            stats.skippedEmptyCommand();
            return null;
        }
        validateWorldMeshAnchor(ctx, mesh, command);

        GpuMeshHandle uploaded = null;
        MeshBuilder drawMesh = mesh;
        RenderPipeline drawPipeline = command.pipeline();
        try {
            if (WorldWideLineMeshCompiler.shouldExpand(command)) {
                MeshBuilder wideMesh = WorldWideLineMeshCompiler.compile(command);
                if (wideMesh != null) {
                    drawMesh = wideMesh;
                    drawPipeline = WorldWideLineMeshCompiler.widePipeline(command.pipeline());
                }
            }
            if (drawMesh.getIndicesCount() <= 0) {
                stats.skippedEmptyCommand();
                return null;
            }

            drawPipeline = HdrPipelineVariants.forWorldAttachment(drawPipeline, colorView);
            if (opaque && (command.depthMode() != Renderer3D.DepthMode.MAIN
                    || drawPipeline.getDepthStencilState() == null
                    || drawPipeline.getDepthStencilState().depthTest() == null
                    || !drawPipeline.getDepthStencilState().writeDepth()
                    || drawPipeline.getColorTargetStates().size() != 1
                    || drawPipeline.getColorTargetStates().getFirst().blendFunction().isPresent())) {
                throw new IllegalArgumentException("Opaque world pass requires depth-writing, non-blended geometry: "
                        + drawPipeline.getLocation());
            }
            RenderPipelineSpec spec = RenderPipelineRegistry.global().require(drawPipeline);
            GpuTextureView depthAttachment = opaque ? framebuffer.getDepthTextureView()
                    : resolveDepthView(ctx, command.depthMode(), spec, framebuffer, colorView);
            if (opaque) stats.depthMainBinding();
            // PRE_TRANSLUCENT is an explicit depth contract, never an alias for X-ray.
            // A pipeline can request it through its spec even if depthMode != PRE_DEPTH.
            DepthPolicy depthPolicy = effectiveDepthPolicy(command.depthMode(), spec);
            if ((command.depthMode() == Renderer3D.DepthMode.ENTITY_ONLY
                    || depthPolicy == DepthPolicy.PRE_TRANSLUCENT)
                    && depthAttachment == null) {
                DebugLog.warnOnChange("world3d.required-depth.missing",
                        command.depthMode() + "/" + depthPolicy + "/" + samples(colorView),
                        "[Renderer3D] required depth unavailable: mode=%s policy=%s samples=%d; skipping draw",
                        command.depthMode(), depthPolicy, samples(colorView));
                return null;
            }
            uploaded = CombatantRenderSystem.rhi().dynamicMeshes().upload(drawMesh);
            RhiDrawCommand.Builder draw = RhiDrawCommand.builder("Combatant Renderer3D World Command")
                    .pipeline(drawPipeline)
                    .pipelineSpec(spec)
                    .colorAttachment(colorView)
                    .depthAttachment(depthAttachment)
                    .mesh(uploaded)
                    .transform(transform)
                    .lineWidth(1.0f);

            bindWorldPolicy(ctx, spec, draw);
            command.bindings().applyTo(draw, mc);

            RhiDrawCommand compiled = draw.build();
            uploaded = null;
            stats.submittedCommand(drawMesh.getVertexCount(), drawMesh.getIndicesCount());
            return compiled;
        } finally {
            if (uploaded != null) uploaded.close();
            // Wide-line meshes are pooled by WorldWideLineMeshCompiler and must not be closed here.
        }
    }

    private void validateWorldMeshAnchor(RenderFrameContext ctx, MeshBuilder mesh, WorldDrawCommand command) {
        if (mesh.isWorldCameraAnchored()) {
            return;
        }
        String camera = ctx != null && ctx.camera() != null ? String.valueOf(ctx.camera().position()) : "<no-frame-camera>";
        throw new IllegalStateException("Renderer3D world command was built without explicit camera anchoring: pipeline="
                + command.pipeline()
                + ", depthMode=" + command.depthMode()
                + ", vertices=" + mesh.getVertexCount()
                + ", indices=" + mesh.getIndicesCount()
                + ", frameCamera=" + camera
                + ". Use MeshBuilder.beginWorld(cameraPos) for world meshes; begin()/beginScreen() is only safe for screen-space meshes.");
    }

    private void bindWorldPolicy(RenderFrameContext ctx, RenderPipelineSpec spec, RhiDrawCommand.Builder draw) {
        if (spec != null && spec.bindsWorldFog()) {
            GpuBufferSlice fog = ctx != null && ctx.fogProvider() != null ? ctx.fogProvider().fogUniformSlice() : null;
            if (fog != null) {
                draw.uniform("Fog", fog);
                stats.fogBinding();
            }
        }
    }

    private GpuTextureView resolveDepthView(RenderFrameContext ctx,
                                            Renderer3D.DepthMode mode,
                                            RenderPipelineSpec spec,
                                            RenderTarget framebuffer,
                                            GpuTextureView colorView) {
        DepthPolicy policy = effectiveDepthPolicy(mode, spec);
        if (!policy.needsDepthAttachment()) {
            stats.depthDisabledBinding();
            return null;
        }

        GpuTextureView depth = null;
        if (mode == Renderer3D.DepthMode.ENTITY_ONLY) {
            depth = EntityDepthLayer.depthView();
            stats.depthPrePassBinding();
        } else if (policy == DepthPolicy.PRE_TRANSLUCENT) {
            // Before translucent rendering, the active target contains opaque/player depth
            // and has exactly the same sample count as color, including MSAA.
            if (VanillaBeforeTranslucentPass.renderingEarly()) {
                GpuTextureView earlyDepth = framebuffer != null ? framebuffer.getDepthTextureView() : null;
                if (earlyDepth != null && samples(earlyDepth) == samples(colorView)) {
                    stats.depthPrePassBinding();
                    return earlyDepth;
                }
            }
            // A PRE_DEPTH effect must ignore translucent terrain (notably water),
            // but must still respect the translucent SeeInvisibles player in front.
            // This auxiliary target is based on the opaque snapshot, NOT main depth.
            depth = SeeInvisiblesVisualDepth.preDepthViewFor(colorView);
            if (depth == null) depth = PreTranslucentDepth.getDepthViewFor(colorView);
            stats.depthPrePassBinding();
        } else {
            if (combatant.client.render.iris.IrisEarlyWorldBridge.isRendering()) {
                GpuTextureView earlyDepth = framebuffer != null ? framebuffer.getDepthTextureView() : null;
                if (earlyDepth != null && samples(earlyDepth) == samples(colorView)) {
                    stats.depthMainBinding();
                    return earlyDepth;
                }
            }
            // SeeInvisibles remains normally alpha-blended in the scene. Late 3D visuals
            // depth-test against a separate scene+player silhouette, not an altered scene depth.
            depth = SeeInvisiblesVisualDepth.depthViewFor(colorView);
            if (depth == null) {
                DepthProvider provider = ctx != null ? ctx.depthProvider() : null;
                depth = provider != null ? provider.depthAttachment() : null;
            }
            stats.depthMainBinding();
        }

        int requiredSamples = samples(colorView);
        if (depth != null && samples(depth) == requiredSamples) {
            return depth;
        }
        if (policy == DepthPolicy.PRE_TRANSLUCENT || mode == Renderer3D.DepthMode.ENTITY_ONLY) {
            return null;
        }
        GpuTextureView framebufferDepth = framebuffer != null ? framebuffer.getDepthTextureView() : null;
        return framebufferDepth != null && samples(framebufferDepth) == requiredSamples
                ? framebufferDepth
                : null;
    }

    private static int samples(GpuTextureView view) {
        if (view == null || view.texture() == null) return 1;
        return view.texture() instanceof IMsaaTexture msaa && msaa.combatant$isMsaa()
                ? msaa.combatant$getSamples()
                : 1;
    }
}
