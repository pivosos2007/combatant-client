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
import java.util.LinkedHashMap;
import java.util.Map;

@PostProcessRegister
public final class WorldScanWaves implements PostProcessRegionedPass {
    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private final Vector4f clip = new Vector4f();
    static final int MAX_WAVES = 16;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("ScanWaves");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    static {
        if (BLOCK.member("u_Waves").count() != MAX_WAVES * 6) throw new IllegalStateException("ScanWaves capacity mismatch");
    }
    private final Map<Object, List<Wave>> submissions = new LinkedHashMap<>();
    private final ArrayList<Wave> activeBatch = new ArrayList<>(MAX_WAVES);
    private long frame = Long.MIN_VALUE;
    public record Wave(Vec3 center, float radius, float width, float progress, float intensity,
                       int primary, int secondary, float distortion, float spikes, float desaturate, boolean local) {}

    /**
     * Replaces the owner's requests for the current render frame. An empty list removes the owner.
     * Submit before the post-process pass consumes the frame; requests do not persist across frames.
     */
    public static void submit(Object owner, List<Wave> requests) {
        WorldScanWaves pass = PostProcessManager.get(WorldScanWaves.class);
        long id = frameId();
        if (pass.frame != id) { pass.submissions.clear(); pass.frame = id; }
        pass.replaceRequests(owner, requests);
    }

    void replaceRequests(Object owner, List<Wave> requests) {
        if (requests.isEmpty()) submissions.remove(owner);
        else submissions.put(owner, List.copyOf(requests));
    }

    List<Wave> collectBatch() {
        activeBatch.clear();
        for (List<Wave> requests : submissions.values()) {
            for (Wave wave : requests) {
                if (activeBatch.size() == MAX_WAVES) activeBatch.removeFirst();
                activeBatch.add(wave);
            }
        }
        submissions.clear();
        return activeBatch;
    }
    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }
    @Override public boolean isActive() { return frame == frameId() && !submissions.isEmpty(); }
    @Override public int getPriority() { return 4; }
    @Override public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (!isActive()) return PostProcessRenderResult.NONE;
        List<Wave> batch = collectBatch();
        try {
            if (batch.isEmpty()) return PostProcessRenderResult.NONE;
            return renderBatch(batch, execution, allowLocalRegion);
        } finally {
            batch.clear();
        }
    }

    private PostProcessRenderResult renderBatch(List<Wave> batch,
                                                PostProcessExecutionContext execution,
                                                boolean allowLocalRegion) {
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth,width,height)) depth = execution.context().preTranslucentDepth();
        boolean hasDepth = WorldJumpShockwaves.depthSampleable(depth,width,height);
        boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, projection)) {
            return PostProcessRenderResult.NONE;
        }
        if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverse)) {
            return PostProcessRenderResult.NONE;
        }
        DrawScissor region = allowLocalRegion
                ? regionForWaves(projection, camera, batch, width, height, 2.0) : null;
        WRITER.mat4("u_InvViewProj",0,inverse)
                .vec4("u_Frame",batch.size(),hasDepth?1:0,reverseZ?1:2,reverseZ?0:-1)
                .vec4("u_GridOrigin",grid(camera.x),grid(camera.y),grid(camera.z),0);
        int index = 0;
        for (Wave w : batch) {
            double relativeX = w.center.x - camera.x;
            double relativeY = w.center.y - camera.y;
            double relativeZ = w.center.z - camera.z;
            float x = (float) relativeX, y = (float) relativeY, z = (float) relativeZ;
            projection.transform(clip.set(x, y, z, 1));
            boolean front = clip.w > 0.001f;
            WRITER.vec4("u_Waves",index++,x,y,z,w.radius);
            putColor(index++,w.primary); putColor(index++,w.secondary);
            WRITER.vec4("u_Waves",index++,w.width,w.progress,w.intensity,w.local?1:0);
            WRITER.vec4("u_Waves",index++,front?clip.x/clip.w*0.5f+0.5f:0.5f,
                    front?clip.y/clip.w*0.5f+0.5f:0.5f,w.distortion,w.spikes);
            WRITER.vec4("u_Waves",index++,w.desaturate,
                    front || (w.local && relativeX * relativeX + relativeY * relativeY + relativeZ * relativeZ < 4) ? 1 : 0,0,0);
        }
        while (index < MAX_WAVES * 6) WRITER.vec4("u_Waves",index++,0,0,0,0);
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant scan waves")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat()==GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_SCAN_WAVE_HDR : ScreenEffectPipelines.POSTPROCESS_SCAN_WAVE)
                .uniform("ScanWaves",WRITER.upload(1))
                .sampler("u_Texture",execution.source(),PostProcessManager.getSampler())
                .sampler("u_Depth",hasDepth?depth:execution.source(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .scissor(region)
                .build());
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }
    static @Nullable DrawScissor regionForWaves(@Nullable Matrix4f viewProjection,
                                                      @Nullable Vec3 camera,
                                                      @Nullable List<Wave> waves,
                                                      int width,
                                                      int height,
                                                      double paddingPixels) {
        if (viewProjection == null || camera == null || waves == null || waves.isEmpty()
                || width <= 0 || height <= 0 || !Double.isFinite(paddingPixels) || paddingPixels < 0.0) return null;
        DrawScissor union = null;
        for (Wave wave : waves) {
            if (wave == null || wave.center == null || !Float.isFinite(wave.radius) || wave.radius < 0f
                    || !Float.isFinite(wave.distortion) || !Float.isFinite(wave.spikes)
                    || !Float.isFinite(wave.desaturate)) return null;
            // Screen-space distortion, spikes and desaturation affect pixels outside the world sphere.
            if (wave.distortion > 0f || wave.spikes > 0f || wave.desaturate > 0f) return null;
            Vec3 center = wave.center;
            if (!Double.isFinite(center.x) || !Double.isFinite(center.y) || !Double.isFinite(center.z)) return null;
            // The shader's derivative AA can extend the visible edge by at most 0.30 world units.
            double extent = (double) wave.radius + 0.35;
            if (!Double.isFinite(extent)) return null;
            DrawScissor part = WorldPostProcessRegion.project(viewProjection, camera,
                    center.x - extent, center.y - extent, center.z - extent,
                    center.x + extent, center.y + extent, center.z + extent,
                    width, height, paddingPixels);
            if (part == null || part.empty()) return null;
            union = union == null ? part : WorldPostProcessRegion.union(union, part);
            if (union == null) return null;
        }
        if (union == null || WorldPostProcessRegion.coversTarget(union, width, height)) return null;
        return union;
    }
    private static float grid(double x) { return (float)(x - Math.floor(x/184.32)*184.32); }
    private static void putColor(int index,int color) {
        WRITER.vec4("u_Waves",index,((color>>>16)&255)/255f,((color>>>8)&255)/255f,(color&255)/255f,(color>>>24)/255f);
    }
}
