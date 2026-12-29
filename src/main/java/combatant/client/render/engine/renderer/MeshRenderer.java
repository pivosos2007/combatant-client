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
import com.mojang.blaze3d.pipeline.RenderPipeline;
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

import java.util.Arrays;
import java.util.List;

public final class MeshRenderer {
    private static final MeshRenderer INSTANCE = new MeshRenderer();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static boolean taken;
    private final Bindings bindings = new Bindings();
    private final RhiDrawCommand.Builder commandBuilder = RhiDrawCommand.builder("Combatant MeshRenderer");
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
        bindings.uniform(name, slice);
        return this;
    }

    public MeshRenderer sampler(String name, GpuTextureView view, GpuSampler sampler) {
        bindings.sampler(name, view, sampler);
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
        RhiDrawCommand.Builder command = commandBuilder.reset("Combatant MeshRenderer");
        GpuMeshHandle uploaded = null;
        try {
            if (pipeline == null) return;
            if (colorAttachment == null) return;

            if (mesh != null && mesh.isBuilding()) mesh.end();

            if (mesh == null) return;
            int indexCount = mesh.getIndicesCount();
            if (indexCount <= 0) return;

            uploaded = CombatantRenderSystem.rhi().dynamicMeshes().upload(mesh);

            command.pipeline(pipeline)
                    .colorAttachment(colorAttachment)
                    .depthAttachment(depthAttachment)
                    .clearColor(clearColorArgb)
                    .mesh(uploaded)
                    .transform(transform);

            bindings.applyTo(command);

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
            bindings.clear();
            taken = false;
        }
    }

    /**
     * Reusable ordered binding storage for one draw. Parallel arrays avoid per-bind hash-node and
     * record allocation; duplicate names replace in place and null arguments are ignored.
     */
    static final class Bindings {
        private static final int INITIAL_CAPACITY = 4;
        private String[] uniformNames = new String[INITIAL_CAPACITY];
        private GpuBufferSlice[] uniformSlices = new GpuBufferSlice[INITIAL_CAPACITY];
        private int uniformCount;
        private String[] samplerNames = new String[INITIAL_CAPACITY];
        private GpuTextureView[] samplerViews = new GpuTextureView[INITIAL_CAPACITY];
        private GpuSampler[] samplerSamplers = new GpuSampler[INITIAL_CAPACITY];
        private int samplerCount;

        void uniform(String name, GpuBufferSlice slice) {
            if (name == null || slice == null) return;
            for (int i = 0; i < uniformCount; i++) {
                if (uniformNames[i].equals(name)) {
                    uniformSlices[i] = slice;
                    return;
                }
            }
            if (uniformCount == uniformNames.length) {
                int next = uniformNames.length * 2;
                uniformNames = Arrays.copyOf(uniformNames, next);
                uniformSlices = Arrays.copyOf(uniformSlices, next);
            }
            uniformNames[uniformCount] = name;
            uniformSlices[uniformCount] = slice;
            uniformCount++;
        }

        void sampler(String name, GpuTextureView view, GpuSampler sampler) {
            if (name == null || view == null || sampler == null) return;
            for (int i = 0; i < samplerCount; i++) {
                if (samplerNames[i].equals(name)) {
                    samplerViews[i] = view;
                    samplerSamplers[i] = sampler;
                    return;
                }
            }
            if (samplerCount == samplerNames.length) {
                int next = samplerNames.length * 2;
                samplerNames = Arrays.copyOf(samplerNames, next);
                samplerViews = Arrays.copyOf(samplerViews, next);
                samplerSamplers = Arrays.copyOf(samplerSamplers, next);
            }
            samplerNames[samplerCount] = name;
            samplerViews[samplerCount] = view;
            samplerSamplers[samplerCount] = sampler;
            samplerCount++;
        }

        void applyTo(RhiDrawCommand.Builder command) {
            for (int i = 0; i < uniformCount; i++) {
                command.uniform(uniformNames[i], uniformSlices[i]);
            }
            for (int i = 0; i < samplerCount; i++) {
                command.sampler(samplerNames[i], samplerViews[i], samplerSamplers[i]);
            }
        }

        void clear() {
            for (int i = 0; i < uniformCount; i++) {
                uniformNames[i] = null;
                uniformSlices[i] = null;
            }
            uniformCount = 0;
            for (int i = 0; i < samplerCount; i++) {
                samplerNames[i] = null;
                samplerViews[i] = null;
                samplerSamplers[i] = null;
            }
            samplerCount = 0;
        }

        int uniformCount() {
            return uniformCount;
        }

        String uniformName(int index) {
            return uniformNames[index];
        }

        GpuBufferSlice uniformSlice(int index) {
            return uniformSlices[index];
        }

        int samplerCount() {
            return samplerCount;
        }

        String samplerName(int index) {
            return samplerNames[index];
        }

        GpuTextureView samplerView(int index) {
            return samplerViews[index];
        }

        GpuSampler samplerSampler(int index) {
            return samplerSamplers[index];
        }
    }
}
