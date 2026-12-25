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
import combatant.client.render.effects.vapor.VaporMotion;
import combatant.client.render.effects.vapor.VaporTiles;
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
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

@PostProcessRegister
public final class WorldGlassVapor implements PostProcessRegionedPass {
    public static final int MAX_DROPS = VaporTiles.CAPACITY;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("GlassVapor");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    static {
        if (BLOCK.member("u_Blobs").count() != MAX_DROPS * 4
                || BLOCK.member("u_Tiles").count() != VaporTiles.COLUMNS * VaporTiles.ROWS * VaporTiles.WORDS / 4) {
            throw new IllegalStateException("GlassVapor capacity mismatch");
        }
    }
    private final VaporTiles tiles = new VaporTiles();
    private final Matrix4f viewProjection = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private final Vector4f clip = new Vector4f();
    private List<Blob> blobs = List.of();
    private Material material;
    private long frame = Long.MIN_VALUE;
    private boolean localRegionValid;
    private NativeDrawScissor localRegion;

    public record Blob(Vec3 center, float horizontal, float vertical, float envelope, int argb, float phase) {}
    public record Material(boolean depthTest, float distortion, float ripple, float rim, float chroma,
                           float reflection, float opacity, float tint) {}

    /**
     * Replaces the current frame's input; blob centers and extents are in world coordinates.
     * Input beyond {@link #MAX_DROPS} is discarded. Submit before the post-process pass.
     */
    public static void submit(List<Blob> blobs, Material material) {
        WorldGlassVapor pass = PostProcessManager.get(WorldGlassVapor.class);
        pass.blobs = List.copyOf(blobs.subList(0, Math.min(MAX_DROPS, blobs.size())));
        pass.material = material;
        pass.frame = frameId();
    }

    public static void clear() { PostProcessManager.get(WorldGlassVapor.class).clearPending(); }

    private void clearPending() { blobs = List.of(); material = null; frame = Long.MIN_VALUE; }

    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    @Override public boolean isActive() { return !blobs.isEmpty() && material != null && frame == frameId(); }
    @Override public int getPriority() { return 3; }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (!isActive()) return PostProcessRenderResult.NONE;
        return renderBatch(execution, allowLocalRegion);
    }

    private PostProcessRenderResult renderBatch(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        List<Blob> batch = blobs;
        Material optics = material;
        clearPending();
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth, width, height)) depth = execution.context().preTranslucentDepth();
        if (optics.depthTest && !WorldJumpShockwaves.depthSampleable(depth, width, height)) {
            return PostProcessRenderResult.NONE;
        }
        boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) {
            return PostProcessRenderResult.NONE;
        }
        if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverse)) {
            return PostProcessRenderResult.NONE;
        }
        localRegionValid = allowLocalRegion;
        localRegion = null;
        float aspect = width / (float) height;
        tiles.clear();
        int count = 0;
        for (Blob blob : batch) if (pack(blob, count, aspect, width, height, camera)) count++;
        if (count == 0) return PostProcessRenderResult.NONE;
        NativeDrawScissor region = null;
        if (localRegionValid && localRegion != null) {
            if (localRegion.empty()) return PostProcessRenderResult.NONE;
            if (!WorldPostProcessRegion.coversTarget(localRegion, width, height)) region = localRegion;
        }
        localRegionValid = false;
        localRegion = null;
        WRITER.mat4("u_InvViewProj", 0, inverse)
                .vec4("u_Frame", count, aspect, (System.nanoTime() % 100_000_000_000L) * 1e-9f, optics.depthTest ? 1 : 0)
                .vec4("u_DepthTransform", reverseZ ? 1 : 2, reverseZ ? 0 : -1, 0, 0)
                .vec4("u_Optics", 0.016f * optics.distortion, 0.008f * optics.ripple, optics.rim, optics.chroma * 0.6f)
                .vec4("u_Material", optics.opacity, optics.tint, optics.reflection, 0);
        // Each 16-bit mask is exactly representable in a float. No integer UBO extension is needed.
        for (int tile = 0; tile < VaporTiles.COLUMNS * VaporTiles.ROWS; tile++) {
            for (int group = 0; group < VaporTiles.WORDS / 4; group++) {
                int word = group * 4;
                WRITER.vec4("u_Tiles", tile * 2 + group, tiles.word(tile, word), tiles.word(tile, word + 1),
                        tiles.word(tile, word + 2), tiles.word(tile, word + 3));
            }
        }
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant glass vapor")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_GLASS_VAPOR_HDR : ScreenEffectPipelines.POSTPROCESS_GLASS_VAPOR)
                .uniform("GlassVapor", WRITER.upload(1))
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .sampler("u_Depth", optics.depthTest ? depth : execution.source(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .scissor(region)
                .build());
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }

    private boolean pack(Blob blob, int index, float aspect, int width, int height, Vec3 camera) {
        Vec3 center = blob.center.subtract(camera);
        float x = (float) center.x, y = (float) center.y, z = (float) center.z;
        viewProjection.transform(clip.set(x, y, z, 1));
        if (!Float.isFinite(clip.w) || clip.w <= 0.05f) return false;
        float distance = (float) center.length();
        float extent = Math.max(blob.horizontal, blob.vertical);
        float wx = viewProjection.m03() * blob.horizontal;
        float wy = viewProjection.m13() * blob.vertical;
        float wz = viewProjection.m23() * blob.horizontal;
        float depthExtent = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        float envelope = blob.envelope * VaporMotion.nearProjectionFade(clip.w, depthExtent);
        if (envelope <= 0.01f) return false;
        float nx = clip.x / clip.w, ny = clip.y / clip.w;
        float u = nx * 0.5f + 0.5f, v = ny * 0.5f + 0.5f;
        float scaleX = 0.5f * aspect / clip.w, scaleY = 0.5f / clip.w;
        float ax = (viewProjection.m00() - nx * viewProjection.m03()) * blob.horizontal * scaleX;
        float ay = (viewProjection.m01() - ny * viewProjection.m03()) * blob.horizontal * scaleY;
        float bx = (viewProjection.m10() - nx * viewProjection.m13()) * blob.vertical * scaleX;
        float by = (viewProjection.m11() - ny * viewProjection.m13()) * blob.vertical * scaleY;
        float cx = (viewProjection.m20() - nx * viewProjection.m23()) * blob.horizontal * scaleX;
        float cy = (viewProjection.m21() - ny * viewProjection.m23()) * blob.horizontal * scaleY;
        float xx = ax * ax + bx * bx + cx * cx;
        float xy = ax * ay + bx * by + cx * cy;
        float yy = ay * ay + by * by + cy * cy;
        if (xx < 1e-12f || yy < 1e-12f) return false;
        float l00 = (float) Math.sqrt(xx);
        float l10 = xy / l00;
        float residual = yy - l10 * l10;
        if (residual < 1e-12f) return false;
        float l11 = (float) Math.sqrt(residual);
        float extentU = l00 / aspect, extentV = (float) Math.sqrt(yy);
        envelope *= VaporMotion.screenProjectionFade(extentU, extentV)
                * VaporMotion.smooth((Math.min(extentU * width, extentV * height) - 0.5f) / 1.5f);
        if (envelope <= 0.01f || !tiles.add(index, u, v, extentU * 1.11f + 1.0f / width, extentV * 1.11f + 1.0f / height)) return false;
        if (localRegionValid) {
            double halfU = (double) extentU * 1.11;
            double halfV = (double) extentV * 1.11;
            double centerX = (double) u * width;
            double centerY = (double) (1.0 - v) * height;
            double pixelHalfX = halfU * width;
            double pixelHalfY = halfV * height;
            if (!Double.isFinite(centerX) || !Double.isFinite(centerY)
                    || !Double.isFinite(pixelHalfX) || !Double.isFinite(pixelHalfY)) {
                localRegionValid = false;
                localRegion = null;
            } else {
                int left = (int) Math.clamp(Math.floor(centerX - pixelHalfX - 2.0), 0.0, width);
                int right = (int) Math.clamp(Math.ceil(centerX + pixelHalfX + 2.0), 0.0, width);
                int top = (int) Math.clamp(Math.floor(centerY - pixelHalfY - 2.0), 0.0, height);
                int bottom = (int) Math.clamp(Math.ceil(centerY + pixelHalfY + 2.0), 0.0, height);
                NativeDrawScissor piece = right > left && bottom > top
                        ? new NativeDrawScissor(left, top, right - left, bottom - top)
                        : new NativeDrawScissor(0, 0, 0, 0);
                localRegion = localRegion == null ? piece : WorldPostProcessRegion.union(localRegion, piece);
                if (localRegion == null) localRegionValid = false;
            }
        }
        int argb = blob.argb;
        WRITER.vec4("u_Blobs", index * 4, u, v, distance, envelope);
        WRITER.vec4("u_Blobs", index * 4 + 1, 1 / l00, 0, -l10 / (l00 * l11), 1 / l11);
        WRITER.vec4("u_Blobs", index * 4 + 2, ((argb >>> 16) & 255) / 255f, ((argb >>> 8) & 255) / 255f,
                (argb & 255) / 255f, ((argb >>> 24) & 255) / 255f);
        WRITER.vec4("u_Blobs", index * 4 + 3, blob.phase, extentU, extentV, extent);
        return true;
    }
}
