/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.renderer.Renderer3D;
import org.joml.Matrix4f;

import java.util.function.Consumer;

/** Runs after opaque terrain has closed its render pass and before the transparency depth snapshot. */
public final class WorldOpaqueGeometryPass {
    private static Renderer3D renderer;

    private WorldOpaqueGeometryPass() {}

    public static boolean render(RenderTarget target, Consumer<Renderer3D> geometry) {
        if (target == null || target.getColorTextureView() == null || target.getDepthTextureView() == null) return false;
        var camera = CombatantWorldMatrices.cameraPosition();
        var view = CombatantWorldMatrices.positionMatrix();
        var projection = CombatantWorldMatrices.renderProjectionMatrix();
        if (camera == null || view == null || projection == null) return false;
        if (renderer == null) renderer = new Renderer3D(WorldRenderPipelines.WORLD_COLORED_LINES_DEPTH,
                WorldRenderPipelines.WORLD_COLORED_DEPTH);
        Matrix4f oldProjection = MeshRenderer.projection();
        boolean oldRendering = RenderState.rendering3D;
        var oldCamera = RenderState.cameraPos;
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.WORLD_BEFORE_TRANSLUCENT)) {
            modelView.identity();
            modelView.mul(view);
            RenderState.rendering3D = true;
            RenderState.cameraPos = camera;
            MeshRenderer.setProjection(projection);
            renderer.begin(camera);
            geometry.accept(renderer);
            return renderer.renderOpaque(target);
        } finally {
            renderer.discardPending();
            modelView.popMatrix();
            RenderState.rendering3D = oldRendering;
            RenderState.cameraPos = oldCamera;
            MeshRenderer.setProjection(oldProjection);
        }
    }
}
