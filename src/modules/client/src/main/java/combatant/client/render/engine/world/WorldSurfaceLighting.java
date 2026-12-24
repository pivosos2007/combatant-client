/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import combatant.client.render.engine.pipeline.world.WorldLitPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import org.joml.Vector3fc;

/** Samples block/sky light at world positions. Cache lifetime is one geometry submission. */
public final class WorldSurfaceLighting {
    private final ClientLevel level;
    private final Renderer3D.BatchBindings bindings;
    private final Long2IntOpenHashMap cells = new Long2IntOpenHashMap();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private WorldSurfaceLighting(ClientLevel level, Renderer3D.BatchBindings bindings) {
        this.level = level;
        this.bindings = bindings;
        cells.defaultReturnValue(-1);
    }

    public static WorldSurfaceLighting capture(Minecraft mc) {
        if (mc == null || mc.level == null || mc.gameRenderer == null) return null;
        var lightmap = mc.gameRenderer.levelLightmap();
        var lights = RenderSystem.getShaderLights();
        if (lightmap == null || lights == null) return null;
        return new WorldSurfaceLighting(mc.level, Renderer3D.BatchBindings.none()
                .withSampler("u_Lightmap", lightmap, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST))
                .withUniform("Lighting", lights));
    }

    public MeshBuilder batch(Renderer3D renderer, Identifier texture) {
        return renderer.batch(texture == null ? WorldLitPipelines.COLORED : WorldLitPipelines.TEXTURED,
                Renderer3D.DepthMode.MAIN, texture == null ? bindings : bindings.withSampler("u_Texture", texture));
    }

    public int light(double x, double y, double z) {
        pos.set((int)Math.floor(x), (int)Math.floor(y), (int)Math.floor(z));
        long key = pos.asLong();
        int value = cells.get(key);
        if (value < 0) {
            value = level.getBrightness(LightLayer.BLOCK, pos) | (level.getBrightness(LightLayer.SKY, pos) << 4);
            cells.put(key, value);
        }
        return value;
    }

    /** Normal is in world axes; light is the packed pair of 0..15 light levels from {@link #light}. */
    public static int vertex(MeshBuilder mesh, double x, double y, double z, float u, float v,
                             int color, Vector3fc normal, int light) {
        return mesh.vec3(x, y, z).raw2(u, v).colorArgb(color)
                .raw3(normal.x(), normal.y(), normal.z())
                .raw2(((light & 15) + 0.5f) / 16.0f, (((light >>> 4) & 15) + 0.5f) / 16.0f).next();
    }
}
