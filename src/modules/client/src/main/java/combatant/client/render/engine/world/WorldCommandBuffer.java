/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.world.phys.Vec3;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.List;

/**
 * World command buffer owned by Renderer3D facade.
 */
public final class WorldCommandBuffer {
    private final WorldBatcher batcher = new WorldBatcher();

    public void beginFrame() {
        batcher.beginFrame();
    }

    public void beginFrame(Vec3 cameraAnchor) {
        batcher.beginFrame(cameraAnchor);
    }

    public MeshBuilder batch(RenderPipeline pipeline,
                             Renderer3D.DepthMode depthMode,
                             float lineWidth,
                             Renderer3D.BatchBindings bindings) {
        return batcher.batch(pipeline, depthMode, lineWidth, bindings);
    }

    public List<WorldDrawCommand> commands() {
        return batcher.commands();
    }

    public int size() {
        return batcher.commandCount();
    }

    public void clearAfterSubmit() {
        batcher.clearAfterSubmit();
    }
}
