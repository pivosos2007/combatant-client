/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import com.mojang.renderpearl.api.GpuFormat;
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
public final class WorldHitBubbles implements PostProcessRegionedPass {
    private final Matrix4f viewProjection = new Matrix4f();
    public static final int MAX_BUBBLES = 16;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("HitBubbles");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    static {
        if (BLOCK.member("u_Ripples").count() != MAX_BUBBLES) throw new IllegalStateException("HitBubbles capacity mismatch");
    }

    public record Ripple(Vec3 center, float progress) {}
    private record Batch(List<Ripple> ripples, float size, float strength, float warp, float saturation,
                         float tint, int[] colors, long time) {}
    private Batch pending;
    private long frame = Long.MIN_VALUE;

    public static void submit(List<Ripple> ripples, float size, float strength, float warp, float saturation,
                              float tint, int[] colors, long time) {
        WorldHitBubbles pass = PostProcessManager.get(WorldHitBubbles.class);
        if (ripples.isEmpty()) { pass.clearPending(); return; }
        pass.pending = new Batch(List.copyOf(ripples.subList(0, Math.min(MAX_BUBBLES, ripples.size()))),
                size, strength, warp, saturation, tint, colors == null ? null : colors.clone(), time);
        pass.frame = frameId();
    }

    public static void clear() { PostProcessManager.get(WorldHitBubbles.class).clearPending(); }

    private void clearPending() { pending = null; frame = Long.MIN_VALUE; }
    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }
    @Override public boolean isActive() { return pending != null && frame == frameId(); }
    @Override public int getPriority() { return 3; }

    @Override
    public PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion) {
        if (!isActive()) return PostProcessRenderResult.NONE;
        Batch batch = pending;
        clearPending();
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null) return PostProcessRenderResult.NONE;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return PostProcessRenderResult.NONE;
        float aspect = width / (float) height;
        float thickness = Math.max(0.06f, Math.min(0.22f, batch.size * 0.4f));
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) {
            return PostProcessRenderResult.NONE;
        }
        Vector4f projected = new Vector4f();
        int count = 0;
        NativeDrawScissor region = null;
        boolean regionValid = allowLocalRegion;
        for (Ripple ripple : batch.ripples) {
            Vec3 relative = ripple.center.subtract(camera);
            viewProjection.transform(projected.set((float) relative.x, (float) relative.y, (float) relative.z, 1));
            if (!(projected.w > 0.0001f)) continue;
            float x = projected.x / projected.w * 0.5f + 0.5f;
            float y = projected.y / projected.w * 0.5f + 0.5f;
            float progress = ripple.progress;
            float reach = progress * batch.size * 1.02f + thickness * 1.5f;
            if (!Float.isFinite(x) || !Float.isFinite(y) || x < -reach / aspect || x > 1 + reach / aspect
                    || y < -reach || y > 1 + reach) continue;
            if (regionValid) {
                if (!Float.isFinite(reach) || reach < 0.0f) {
                    regionValid = false;
                    region = null;
                } else {
                    double rx = (double) reach / aspect * width;
                    double ry = (double) reach * height;
                    double centerX = (double) x * width;
                    double centerY = (double) (1.0 - y) * height;
                    if (!Double.isFinite(rx) || !Double.isFinite(ry) || !Double.isFinite(centerX)
                            || !Double.isFinite(centerY)) {
                        regionValid = false;
                        region = null;
                    } else {
                        int left = (int) Math.clamp(Math.floor(centerX - rx - 2.0), 0.0, width);
                        int right = (int) Math.clamp(Math.ceil(centerX + rx + 2.0), 0.0, width);
                        int top = (int) Math.clamp(Math.floor(centerY - ry - 2.0), 0.0, height);
                        int bottom = (int) Math.clamp(Math.ceil(centerY + ry + 2.0), 0.0, height);
                        NativeDrawScissor piece = right > left && bottom > top
                                ? new NativeDrawScissor(left, top, right - left, bottom - top)
                                : new NativeDrawScissor(0, 0, 0, 0);
                        region = region == null ? piece : WorldPostProcessRegion.union(region, piece);
                        if (region == null) regionValid = false;
                    }
                }
            }
            WRITER.vec4("u_Ripples", count++, x, y, progress, 0);
        }
        if (count == 0) return PostProcessRenderResult.NONE;
        if (regionValid && region != null) {
            if (region.empty()) return PostProcessRenderResult.NONE;
            if (WorldPostProcessRegion.coversTarget(region, width, height)) region = null;
        } else {
            region = null;
        }
        for (int i = count; i < MAX_BUBBLES; i++) WRITER.vec4("u_Ripples", i, 0, 0, 0, 0);
        WRITER.vec4("u_Frame", count, aspect, Math.floorMod(batch.time, 100_000L) / 1000.0f, batch.size)
                .vec4("u_Material", batch.strength * 0.018f, batch.warp * 0.01f, 1 + batch.saturation, batch.tint);
        for (int i = 0; i < 4; i++) {
            int c = batch.colors == null ? 0 : batch.colors[i];
            WRITER.vec4("u_Colors", i, ((c >>> 16) & 255) / 255.0f, ((c >>> 8) & 255) / 255.0f,
                    (c & 255) / 255.0f, ((c >>> 24) & 255) / 255.0f);
        }
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant HitBubbles")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_HIT_BUBBLES_HDR : ScreenEffectPipelines.POSTPROCESS_HIT_BUBBLES)
                .uniform("HitBubbles", WRITER.upload(1))
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .scissor(region)
                .build());
        return region != null ? PostProcessRenderResult.region(region) : PostProcessRenderResult.FULL;
    }
}
