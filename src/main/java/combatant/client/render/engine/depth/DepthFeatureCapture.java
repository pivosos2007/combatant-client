/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.depth;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.mixins.accessors.LevelRendererAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.MeshRenderer;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/** Private per-consumer feature resources and render-state scope for auxiliary depth passes. */
final class DepthFeatureCapture {
    private final String projectionName;
    private final SubmitNodeStorage submits = new SubmitNodeStorage();
    private RenderResourceManager owner;
    private ProjectionMatrixBuffer projectionBuffer;
    private RenderBuffers buffers;
    private FeatureRenderDispatcher dispatcher;

    DepthFeatureCapture(String projectionName) {
        this.projectionName = projectionName;
    }

    boolean ensure(Minecraft mc, RenderResourceManager requestedOwner) {
        if (owner != null && owner != requestedOwner)
            throw new IllegalStateException("Depth feature capture must be detached before backend replacement");
        if (dispatcher != null && projectionBuffer != null && buffers != null) return true;
        if (mc.getModelManager() == null || mc.getAtlasManager() == null || mc.font == null) return false;
        owner = requestedOwner;
        try {
            buffers = new RenderBuffers(1);
            dispatcher = new FeatureRenderDispatcher(buffers, mc.getModelManager(), mc.getAtlasManager(),
                    mc.font, mc.gameRenderer.gameRenderState());
            projectionBuffer = new ProjectionMatrixBuffer(projectionName);
            return true;
        } catch (RuntimeException | Error failure) {
            try {
                release();
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    FeatureRenderDispatcher dispatcher() {
        return dispatcher;
    }

    SubmitNodeStorage submits() {
        return submits;
    }

    void clearSubmits() {
        submits.getSubmitsPerOrder().clear();
    }

    void endFrame() {
        buffers.endFrame();
    }

    /** Detaches the private resources, never the pool-owned target or external depth attachments. */
    void release() {
        RenderResourceManager previousOwner = owner;
        FeatureRenderDispatcher previousDispatcher = dispatcher;
        RenderBuffers previousBuffers = buffers;
        ProjectionMatrixBuffer previousProjection = projectionBuffer;
        owner = null;
        dispatcher = null;
        buffers = null;
        projectionBuffer = null;
        try {
            clearSubmits();
        } finally {
            if (previousOwner != null) {
                if (previousDispatcher != null) previousOwner.retire(previousDispatcher::close);
                if (previousBuffers != null) previousOwner.retire(previousBuffers::close);
                if (previousProjection != null) previousOwner.retire(previousProjection::close);
            }
        }
    }

    /** The caller selects whether the auxiliary pass needs Combatant's world-projection state. */
    void withProjection(Matrix4f projection, Matrix4f view, boolean worldState, Runnable draw) {
        var previousProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType previousType = RenderSystem.getProjectionType();
        if (previousProjection == null || previousType == null)
            throw new IllegalStateException("Depth capture requires a restorable projection");
        Matrix4f previousMeshProjection = MeshRenderer.projection();
        Matrix4f previousWorldProjection = worldState ? new Matrix4f(RenderState.worldProjection) : null;
        boolean previousRendering3D = RenderState.rendering3D;
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
            MeshRenderer.setProjection(projection);
            if (worldState) {
                RenderState.worldProjection.set(projection);
                RenderState.rendering3D = true;
            }
            modelView.identity();
            modelView.mul(view);
            draw.run();
        } finally {
            try {
                modelView.popMatrix();
            } finally {
                try {
                    MeshRenderer.setProjection(previousMeshProjection);
                    if (worldState) {
                        RenderState.worldProjection.set(previousWorldProjection);
                        RenderState.rendering3D = previousRendering3D;
                    }
                } finally {
                    RenderSystem.setProjectionMatrix(previousProjection, previousType);
                }
            }
        }
    }

    void submitEntities(LevelRendererAccessor renderer, LevelRenderState state, List<EntityRenderState> selected) {
        try (var ignored = combatant.client.render.visibility.WorldVisibilityService.get().bypassRendering()) {
            withBorrowedStates(state.entityRenderStates, selected,
                    () -> renderer.combatant$invokeSubmitEntities(new PoseStack(), state, submits));
        }
    }

    /** Preserve identity, order and duplicates in the borrowed list, even if submission consumes it. */
    static <T> void withBorrowedStates(List<T> target, List<T> selected, Runnable submit) {
        List<T> previous = new ArrayList<>(target);
        // If a caller selects directly from the target list, preserve the selection before clearing it.
        List<T> replacement = target == selected ? previous : selected;
        try {
            target.clear();
            target.addAll(replacement);
            submit.run();
        } finally {
            target.clear();
            target.addAll(previous);
        }
    }
}
