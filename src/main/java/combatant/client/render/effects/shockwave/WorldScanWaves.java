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

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

@PostProcessRegister
public final class WorldScanWaves implements PostProcessPass {
    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f inverse = new Matrix4f();
    private static final int MAX_WAVES = 16;
    private static final ShaderUniformBindings.Block BLOCK = ShaderUniformBindings.block("ScanWaves");
    private static final ShaderUniformBindings.Writer WRITER = BLOCK.writer();
    static {
        if (BLOCK.member("u_Waves").count() != MAX_WAVES * 6) throw new IllegalStateException("ScanWaves capacity mismatch");
    }
    private final Map<Object, List<Wave>> submissions = new LinkedHashMap<>();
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
        if (requests.isEmpty()) pass.submissions.remove(owner);
        else pass.submissions.put(owner, List.copyOf(requests));
    }
    private static long frameId() {
        var context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }
    @Override public boolean isActive() { return frame == frameId() && !submissions.isEmpty(); }
    @Override public int getPriority() { return 4; }
    @Override public boolean render(PostProcessExecutionContext execution) {
        if (!isActive()) return false;
        List<Wave> batch = new ArrayList<>(MAX_WAVES);
        for (List<Wave> requests : submissions.values()) {
            for (Wave wave : requests) {
                if (batch.size() == MAX_WAVES) batch.removeFirst();
                batch.add(wave);
            }
        }
        submissions.clear();
        if (execution == null || execution.context() == null || execution.source() == null
                || execution.destination() == null) return false;
        int width = execution.context().width(), height = execution.context().height();
        GpuTextureView depth = execution.context().mainDepth();
        if (!WorldJumpShockwaves.depthSampleable(depth,width,height)) depth = execution.context().preTranslucentDepth();
        boolean hasDepth = WorldJumpShockwaves.depthSampleable(depth,width,height);
        boolean reverseZ = execution.rhi().capabilities().zeroToOneDepth();
        var matrices = execution.context().worldMatrices();
        Vec3 camera = matrices != null ? matrices.cameraPosition() : null;
        if (camera == null || !matrices.copyViewProjection(CombatantWorldMatrices.Projection.RENDER, projection)) return false;
        if (!matrices.copyInverseViewProjection(CombatantWorldMatrices.Projection.RENDER, inverse)) return false;
        WRITER.mat4("u_InvViewProj",0,inverse)
                .vec4("u_Frame",batch.size(),hasDepth?1:0,reverseZ?1:2,reverseZ?0:-1)
                .vec4("u_GridOrigin",grid(camera.x),grid(camera.y),grid(camera.z),0);
        Vector4f clip = new Vector4f();
        int index = 0;
        for (Wave w : batch) {
            Vec3 p = w.center.subtract(camera);
            projection.transform(clip.set((float)p.x,(float)p.y,(float)p.z,1));
            boolean front = clip.w > 0.001f;
            WRITER.vec4("u_Waves",index++,(float)p.x,(float)p.y,(float)p.z,w.radius);
            putColor(index++,w.primary); putColor(index++,w.secondary);
            WRITER.vec4("u_Waves",index++,w.width,w.progress,w.intensity,w.local?1:0);
            WRITER.vec4("u_Waves",index++,front?clip.x/clip.w*0.5f+0.5f:0.5f,
                    front?clip.y/clip.w*0.5f+0.5f:0.5f,w.distortion,w.spikes);
            WRITER.vec4("u_Waves",index++,w.desaturate,front || (w.local && p.lengthSqr() < 4) ? 1 : 0,0,0);
        }
        while (index < MAX_WAVES * 6) WRITER.vec4("u_Waves",index++,0,0,0,0);
        execution.rhi().drawFullscreen(FullscreenDrawCommand.builder("Combatant scan waves")
                .colorAttachment(execution.destination())
                .pipeline(execution.destination().texture().getFormat()==GpuFormat.RGBA16_FLOAT
                        ? ScreenEffectPipelines.POSTPROCESS_SCAN_WAVE_HDR : ScreenEffectPipelines.POSTPROCESS_SCAN_WAVE)
                .uniform("ScanWaves",WRITER.upload(1))
                .sampler("u_Texture",execution.source(),PostProcessManager.getSampler())
                .sampler("u_Depth",hasDepth?depth:execution.source(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .build());
        return true;
    }
    private static float grid(double x) { return (float)(x - Math.floor(x/184.32)*184.32); }
    private static void putColor(int index,int color) {
        WRITER.vec4("u_Waves",index,((color>>>16)&255)/255f,((color>>>8)&255)/255f,(color&255)/255f,(color>>>24)/255f);
    }
}
