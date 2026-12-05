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
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessRegister;
import combatant.client.render.engine.rhi.FullscreenDrawCommand;
import combatant.client.render.engine.uniform.ShaderUniformBindings;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import java.util.List;

@PostProcessRegister
public final class WorldExplosionWaves implements PostProcessPass {
    private final Matrix4f viewProjection = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    public static final int MAX_WAVES = 8;
    private List<Shell> shells = List.of();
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
        WorldExplosionWaves pass = PostProcessManager.get(WorldExplosionWaves.class);
        pass.shells = List.copyOf(shells.subList(0, Math.min(MAX_WAVES, shells.size())));
        pass.frame = frameId();
        pass.depthTest = depthTest;
        pass.chromatic = chromatic;
        pass.argb = argb;
    }
    public static void clear() { PostProcessManager.get(WorldExplosionWaves.class).clearPending(); }

    private void clearPending() { shells = List.of(); frame = Long.MIN_VALUE; }
    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }
    @Override public boolean isActive() { return !shells.isEmpty() && frame == frameId(); }
    @Override public int getPriority() { return 2; }

    @Override public boolean render(PostProcessExecutionContext execution) {
        if (!isActive()) return false;
        List<Shell> batch = shells;
        clearPending();
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null) return false;
        int width = execution.context().width(), height = execution.context().height();
        if (width <= 0 || height <= 0) return false;
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth, width, height)) depth = execution.context().preTranslucentDepth();
        if (depthTest && !WorldJumpShockwaves.depthSampleable(depth, width, height)) return false;
        boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, viewProjection)) return false;
        if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverse)) return false;
        float globalFlash = 0;
        for (Shell shell : batch) globalFlash = Math.max(globalFlash, shell.flash);
        WRITER.mat4("u_InvViewProj", 0, inverse)
                .vec4("u_Frame", batch.size(), chromatic, depthTest ? 1 : 0, globalFlash)
                .vec4("u_DepthTransform", reverseZ ? 1 : 2, reverseZ ? 0 : -1, reverseZ ? 0.5f : 0, 0)
                .vec4("u_FlashColor", ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                        (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f);
        Vector4f projected = new Vector4f();
        int index = 0;
        for (Shell shell : batch) {
            Vec3 center = shell.center.subtract(camera);
            float x = (float) center.x, y = (float) center.y, z = (float) center.z;
            viewProjection.transform(projected.set(x, y, z, 1));
            boolean front = projected.w > 0.001f;
            WRITER.vec4("u_Shells", index++, x, y, z, shell.radius);
            WRITER.vec4("u_Shells", index++, shell.thickness, shell.envelope, shell.amplitude, shell.flash);
            WRITER.vec4("u_Shells", index++, front ? projected.x / projected.w * 0.5f + 0.5f : 0.5f,
                    front ? projected.y / projected.w * 0.5f + 0.5f : 0.5f, front ? 1 : 0, (float) center.length());
        }
        while (index < MAX_WAVES * 3) WRITER.vec4("u_Shells", index++, 0, 0, 0, 0);
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant explosion waves")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat() == GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_EXPLOSION_WAVE_HDR : ScreenEffectPipelines.POSTPROCESS_EXPLOSION_WAVE)
                .uniform("ExplosionWaves", WRITER.upload(1))
                .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                .sampler("u_Depth", depthTest ? depth : execution.source(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .build());
        return true;
    }

}
