/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.sodium.terrain;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.ReimaginedVisual;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.uniform.CombatantUniformAllocator;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;

public final class VegetationWindUniforms {
    public static final String BLOCK = "CombatantVegetationWind";
    public static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
            .withUniform(BLOCK, UniformType.UNIFORM_BUFFER).build();
    private static final double SPATIAL_PERIOD = Math.PI * 16.0;
    private static final double PHASE_PERIOD = Math.PI * 2.0 / (170.0 * .0001);
    private static long lastNanos;
    private static long lastFrame = Long.MIN_VALUE;
    private static double phase;
    private static float lastX, lastY, lastZ;

    private VegetationWindUniforms() {}

    public static GpuBufferSlice get(CameraTransform camera) {
        CombatantUniformAllocator allocator = CombatantRenderSystem.uniforms();
        long frame = allocator.frameId();
        ReimaginedVisual visual = Modules.get(ReimaginedVisual.class);
        boolean enabled = visual != null && visual.isVegetationWindEnabled();
        if (frame != lastFrame || !allocator.hasCurrent(BLOCK)) {
            long now = System.nanoTime();
            if (enabled && lastNanos != 0L) {
                double dt = Math.min(.1, Math.max(0.0, (now - lastNanos) * 1e-9));
                phase = (phase + dt * (.25 + visual.windSpeed() * 1.5)) % PHASE_PERIOD;
            }
            lastNanos = enabled ? now : 0L;
        }
        float x = (float) ((camera.intX + (double) camera.fracX) % SPATIAL_PERIOD);
        float y = (float) ((camera.intY + (double) camera.fracY) % SPATIAL_PERIOD);
        float z = (float) ((camera.intZ + (double) camera.fracZ) % SPATIAL_PERIOD);
        if (frame == lastFrame && allocator.hasCurrent(BLOCK) && x == lastX && y == lastY && z == lastZ) {
            return allocator.current(BLOCK);
        }
        float grass = enabled ? visual.windGrassStrength() * 2f : 0f;
        float leaves = enabled ? visual.windLeavesStrength() * 2f : 0f;
        float gusts = enabled && visual.hasWindGusts() ? .04f : 0f;
        GpuBufferSlice slice = allocator.write(BLOCK, 32, 4, buffer -> {
            buffer.putFloat((float) phase).putFloat(grass).putFloat(leaves).putFloat(gusts);
            buffer.putFloat(x).putFloat(y).putFloat(z).putFloat(0f);
        });
        lastFrame = frame;
        lastX = x; lastY = y; lastZ = z;
        return slice;
    }
}
