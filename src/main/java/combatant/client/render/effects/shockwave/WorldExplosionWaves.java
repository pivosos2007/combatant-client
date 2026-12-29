/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessRegionedPass;
import combatant.client.render.engine.postprocess.PostProcessRenderResult;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.postprocess.WorldPostProcessRegion;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

@PostProcessRegister
public final class WorldExplosionWaves implements PostProcessRegionedPass {
    private final Matrix4f viewProjection = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private final Vector4f projected = new Vector4f();
    public static final int MAX_WAVES = 8;
    private ArrayList<Shell> pendingShells = new ArrayList<>(MAX_WAVES);
    private ArrayList<Shell> activeShells = new ArrayList<>(MAX_WAVES);
    private long frame = Long.MIN_VALUE;
    private boolean depthTest;
    private float chromatic;
    private int argb;

    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("ExplosionWaves");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    static {
        if (BLOCK.member("u_Shells").count() != MAX_WAVES * 3) throw new IllegalStateException("ExplosionWaves capacity mismatch");
    }

    public record Shell(Vec3 center, float radius, float thickness, float envelope, float amplitude, float flash) {}

    public static void submit(List<Shell> shells, boolean depthTest, float chromatic, int argb) {
        PostProcessManager.get(WorldExplosionWaves.class).replaceRequests(shells, depthTest, chromatic, argb);
    }

    void replaceRequests(List<Shell> shells, boolean depthTest, float chromatic, int argb) {
        pendingShells.clear();
        int count = Math.min(MAX_WAVES, shells.size());
        for (int i = 0; i < count; i++) pendingShells.add(shells.get(i));
        frame = frameId();
        this.depthTest = depthTest;
        this.chromatic = chromatic;
        this.argb = argb;
    }

    ArrayList<Shell> takePendingShells() {
        ArrayList<Shell> batch = pendingShells;
        pendingShells = activeShells;
        activeShells = batch;
        pendingShells.clear();
        frame = Long.MIN_VALUE;
        return batch;
    }
    public static void clear() { PostProcessManager.get(WorldExplosionWaves.class).clearPending(); }

    private void clearPending() {
        pendingShells.clear();
        activeShells.clear();
        frame = Long.MIN_VALUE;
    }
    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }
    @Override public boolean isActive() { return !pendingShells.isEmpty() && frame == frameId(); }
    @Override public int getPriority() { return 2; }

    static @Nullable DrawScissor regionForShells(@Nullable Matrix4f viewProjection,
                                                       @Nullable Vec3 camera,
                                                       @Nullable List<Shell> batch,
                                                       int width,
                                                       int height) {
        if (viewProjection == null || camera == null || batch == null || batch.isEmpty()
                || width <= 0 || height <= 0) return null;
        DrawScissor union = null;
        for (Shell shell : batch) {
            if (shell == null || shell.center() == null) return null;
            double extent = (double) shell.radius() + shell.thickness();
            if (!Double.isFinite(extent) || extent < 0.0) return null;
            double cx = shell.center().x, cy = shell.center().y, cz = shell.center().z;
            DrawScissor piece = WorldPostProcessRegion.project(
                    viewProjection, camera,
                    cx - extent, cy - extent, cz - extent,
                    cx + extent, cy + extent, cz + extent, width, height, 2.0);
            if (piece == null) return null;
            union = union == null ? piece : WorldPostProcessRegion.union(union, piece);
            if (union == null) return null;
        }
        if (union == null || WorldPostProcessRegion.coversTarget(union, width, height)) return null;
        return union;
    }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (!isActive()) return PostProcessRenderResult.NONE;
        ArrayList<Shell> batch = takePendingShells();
        try {
            if (execution == null || execution.context() == null || execution.source() == null
                    || execution.destination() == null) return PostProcessRenderResult.NONE;
            int width = execution.context().width(), height = execution.context().height();
            if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
            GpuTextureView depth = execution.context().mainDepth();
            if (!WorldJumpShockwaves.depthSampleable(depth, width, height)) depth = execution.context().preTranslucentDepth();
            if (depthTest && !WorldJumpShockwaves.depthSampleable(depth, width, height)) return PostProcessRenderResult.NONE;
            boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
            var matrices = execution.context().worldMatrices();
            Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
            if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) {
                return PostProcessRenderResult.NONE;
            }
            if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverse)) {
                return PostProcessRenderResult.NONE;
            }
            float globalFlash = 0;
            for (Shell shell : batch) globalFlash = Math.max(globalFlash, shell.flash());
            DrawScissor region = null;
            if (allowLocalRegion && globalFlash <= 0.0001f) {
                DrawScissor computed = regionForShells(viewProjection, camera, batch, width, height);
                if (computed != null && computed.empty()) return PostProcessRenderResult.NONE;
                if (computed != null && !WorldPostProcessRegion.coversTarget(computed, width, height)) {
                    region = computed;
                }
            }
            WRITER.mat4("u_InvViewProj", 0, inverse)
                    .vec4("u_Frame", batch.size(), chromatic, depthTest ? 1 : 0, globalFlash)
                    .vec4("u_DepthTransform", reverseZ ? 1 : 2, reverseZ ? 0 : -1, reverseZ ? 0.5f : 0, 0)
                    .vec4("u_FlashColor", ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                            (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f);
            int index = 0;
            for (Shell shell : batch) {
                double relativeX = shell.center.x - camera.x;
                double relativeY = shell.center.y - camera.y;
                double relativeZ = shell.center.z - camera.z;
                float x = (float) relativeX, y = (float) relativeY, z = (float) relativeZ;
                viewProjection.transform(projected.set(x, y, z, 1));
                boolean front = projected.w > 0.001f;
                WRITER.vec4("u_Shells", index++, x, y, z, shell.radius);
                WRITER.vec4("u_Shells", index++, shell.thickness, shell.envelope, shell.amplitude, shell.flash);
                WRITER.vec4("u_Shells", index++, front ? projected.x / projected.w * 0.5f + 0.5f : 0.5f,
                        front ? projected.y / projected.w * 0.5f + 0.5f : 0.5f, front ? 1 : 0,
                        (float) Math.sqrt(relativeX * relativeX + relativeY * relativeY + relativeZ * relativeZ));
            }
            while (index < MAX_WAVES * 3) WRITER.vec4("u_Shells", index++, 0, 0, 0, 0);
            execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant explosion waves")
                    .colorAttachment(execution.destination())
                    .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                            ? ScreenEffectPipelines.POSTPROCESS_EXPLOSION_WAVE_HDR : ScreenEffectPipelines.POSTPROCESS_EXPLOSION_WAVE)
                    .uniform("ExplosionWaves", WRITER.upload(1))
                    .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                    .sampler("u_Depth", depthTest ? depth : execution.source(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                    .scissor(region)
                    .build());
            return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
        } finally {
            batch.clear();
        }
    }

}
