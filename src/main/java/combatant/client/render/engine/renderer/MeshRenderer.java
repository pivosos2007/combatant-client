/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.renderer;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.uniform.impl.UiClipUniforms;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.HashMap;
import java.util.List;

public final class MeshRenderer {
    private static final MeshRenderer INSTANCE = new MeshRenderer();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static boolean taken;
    private final HashMap<String, GpuBufferSlice> uniforms = new HashMap<>();
    private final HashMap<String, SamplerBinding> samplers = new HashMap<>();
    private @Nullable GpuTextureView colorAttachment;
    private @Nullable GpuTextureView depthAttachment;
    private @Nullable Integer clearColorArgb; // OptionalInt in renderpass
    private @Nullable RenderPipeline pipeline;
    private @Nullable MeshBuilder mesh;
    private @Nullable Matrix4f transform;
    private @Nullable UiClipSnapshot analyticClip;

    private MeshRenderer() {
    }

    /**
     * Set per-frame projection matrix used for MeshData UBO. Call from render hook once per frame.
     */
    public static void setProjection(Matrix4f projection) {
        PROJECTION.set(projection);
    }

    public static Matrix4f projection() {
        return new Matrix4f(PROJECTION);
    }

    /** Copies the current projection into caller-owned scratch storage. */
    public static Matrix4f copyProjection(Matrix4f destination) {
        return destination.set(PROJECTION);
    }

    public static MeshRenderer begin() {
        if (taken) throw new IllegalStateException("Previous MeshRenderer.begin() was not ended.");
        taken = true;
        return INSTANCE;
    }

    public MeshRenderer attachments(GpuTextureView color, @Nullable GpuTextureView depth) {
        this.colorAttachment = color;
        this.depthAttachment = depth;
        return this;
    }

    public MeshRenderer attachments(RenderTarget framebuffer) {
        this.colorAttachment = framebuffer.getColorTextureView();
        this.depthAttachment = framebuffer.getDepthTextureView();
        return this;
    }

    /**
     * Optional clear (ARGB). If null -> no clear.
     */
    public MeshRenderer clearColor(@Nullable Integer argb) {
        this.clearColorArgb = argb;
        return this;
    }

    public MeshRenderer pipeline(RenderPipeline pipeline) {
        this.pipeline = pipeline;
        return this;
    }

    public MeshRenderer mesh(MeshBuilder mesh) {
        this.mesh = mesh;
        return this;
    }

    public MeshRenderer mesh(MeshBuilder mesh, Matrix4f matrix) {
        this.mesh = mesh;
        return this.transform(matrix);
    }

    public MeshRenderer mesh(MeshBuilder mesh, PoseStack matrices) {
        this.mesh = mesh;
        return this.transform(matrices.last().pose());
    }

    public MeshRenderer transform(@Nullable Matrix4f matrix) {
        this.transform = matrix;
        return this;
    }

    public MeshRenderer uniform(String name, GpuBufferSlice slice) {
        if (name != null && slice != null) uniforms.put(name, slice);
        return this;
    }

    public MeshRenderer sampler(String name, GpuTextureView view, GpuSampler sampler) {
        if (name != null && view != null && sampler != null) samplers.put(name, new SamplerBinding(view, sampler));
        return this;
    }

    /** The clip table is acquired at encode time, before the draw enters a render pass. */
    public MeshRenderer analyticClip(UiClipSnapshot clip) {
        this.analyticClip = clip;
        return this;
    }

    public void end() {
        finish(null);
    }

    /**
     * Encodes this mesh into an ordered draw stream instead of immediately opening a render pass.
     * The caller owns submission of the list; mesh handles are released by the backend.
     */
    public void endTo(List<RhiDrawCommand> commands) {
        if (commands == null) {
            end();
            return;
        }
        finish(commands);
    }

    private void finish(@Nullable List<RhiDrawCommand> commands) {
        GpuMeshHandle uploaded = null;
        try {
            if (pipeline == null) return;
            if (colorAttachment == null) return;

            if (mesh != null && mesh.isBuilding()) mesh.end();

            if (mesh == null) return;
            int indexCount = mesh.getIndicesCount();
            if (indexCount <= 0) return;

            uploaded = CombatantRenderSystem.rhi().dynamicMeshes().upload(mesh);

            RhiDrawCommand.Builder command = RhiDrawCommand.builder("Combatant MeshRenderer")
                    .pipeline(pipeline)
                    .colorAttachment(colorAttachment)
                    .depthAttachment(depthAttachment)
                    .clearColor(clearColorArgb)
                    .mesh(uploaded)
                    .transform(transform);

            for (var e : uniforms.entrySet()) {
                command.uniform(e.getKey(), e.getValue());
            }
            for (var e : samplers.entrySet()) {
                SamplerBinding b = e.getValue();
                command.sampler(e.getKey(), b.view, b.sampler);
            }

            if (analyticClip != null) UiClipUniforms.bind(command, analyticClip);
            RhiDrawCommand encoded = command.build();
            if (commands != null) {
                commands.add(encoded);
            } else {
                CombatantRenderSystem.rhi().drawMesh(encoded);
            }
            uploaded = null; // backend owns release for this draw
        } finally {
            if (uploaded != null) uploaded.close();
            colorAttachment = null;
            depthAttachment = null;
            clearColorArgb = null;
            pipeline = null;
            mesh = null;
            transform = null;
            analyticClip = null;
            uniforms.clear();
            samplers.clear();
            taken = false;
        }
    }

    private record SamplerBinding(GpuTextureView view, GpuSampler sampler) {
    }
}
