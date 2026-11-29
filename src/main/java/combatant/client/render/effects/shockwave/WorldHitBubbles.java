/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.util.List;

@PostProcessRegister
public final class WorldHitBubbles implements PostProcessPass {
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

    @Override public boolean render(PostProcessExecutionContext execution) {
        if (!isActive()) return false;
        Batch batch = pending;
        clearPending();
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null || RenderState.cameraPos == null) return false;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return false;
        float aspect = width / (float) height;
        float thickness = Math.max(0.06f, Math.min(0.22f, batch.size * 0.4f));
        Matrix4f position = CombatantWorldMatrices.positionMatrix();
        if (position == null) position = new Matrix4f().rotation(new Quaternionf(RenderState.cameraRotation).conjugate());
        Matrix4f projection = CombatantWorldMatrices.renderProjectionMatrix();
        if (projection == null) projection = new Matrix4f(RenderState.worldProjection);
        Matrix4f viewProjection = projection.mul(position);
        Vec3 camera = CombatantWorldMatrices.cameraPosition();
        if (camera == null) camera = RenderState.cameraPos;
        Vector4f projected = new Vector4f();
        int count = 0;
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
            WRITER.vec4("u_Ripples", count++, x, y, progress, 0);
        }
        if (count == 0) return false;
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
                .build());
        return true;
    }
}
