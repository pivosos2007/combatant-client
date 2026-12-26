/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.depth;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixins.accessors.LevelRendererAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.renderer.FeatureTargetRenderer;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** Entity geometry depth without terrain depth. */
public final class EntityDepthLayer {
    private static final DepthFeatureCapture FEATURE = new DepthFeatureCapture("combatant-entity-depth-projection");

    private static RenderTarget target;
    private static boolean valid;
    private static List<EntityRenderState> capturedEntities = List.of();

    private EntityDepthLayer() {
    }

    public static GpuTextureView depthView() {
        if (!valid || target == null) return null;
        GpuTextureView view = target.getDepthTextureView();
        return live(view) ? view : null;
    }

    private static boolean live(GpuTextureView view) {
        return view != null && !view.isClosed() && !view.texture().isClosed();
    }

    private static void invalidateCapture() {
        valid = false;
        target = null;
    }

    public static void reset() {
        invalidateCapture();
        capturedEntities = List.of();
    }

    public static void snapshotEntities(List<EntityRenderState> entities) {
        invalidateCapture();
        capturedEntities = entities == null || entities.isEmpty() ? List.of() : new ArrayList<>(entities);
    }

    /** Detaches private feature resources without closing the pool-owned framebuffer. */
    public static void releaseResources() {
        reset();
        FEATURE.release();
    }

    public static boolean capture(LevelRenderer levelRenderer, LevelRenderState state, int width, int height) {
        invalidateCapture();
        List<EntityRenderState> entities = capturedEntities;
        capturedEntities = List.of();
        if (levelRenderer == null || state == null || state.cameraRenderState == null
                || width <= 0 || height <= 0) {
            return false;
        }

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gameRenderer == null) return false;

        try {
            RenderResourceManager owner = CombatantRenderSystem.resources();
            RenderTarget destination = owner.persistentFramebuffer(
                    "entity-only-depth", width, height, true, "EntityDepthLayer");
            if (destination == null || !live(destination.getColorTextureView())
                    || !live(destination.getDepthTextureView())) return false;

            boolean hasEntities = !entities.isEmpty();
            if (hasEntities && !FEATURE.ensure(minecraft, owner)) return false;

            var encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearColorTexture(destination.getColorTexture(), new Vector4f(0.0f));
            encoder.clearDepthTexture(destination.getDepthTexture(), 0.0);
            if (hasEntities) captureEntities(levelRenderer, state, minecraft, destination, entities);

            // Publish only after the private submit and all render-state restoration succeeded.
            target = destination;
            valid = true;
            return true;
        } catch (RuntimeException | Error failure) {
            // prepareFrame/endFrame may have left the private dispatcher unusable. Never retry it.
            try {
                releaseResources();
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
            }
            if (failure instanceof Error fatal) throw fatal;
            DebugLog.warnOnChange("entity-depth.capture.failure",
                    failure.getClass().getName() + ":" + failure.getMessage(),
                    "[EntityDepthLayer] capture failed: %s: %s",
                    failure.getClass().getSimpleName(), failure.getMessage());
            return false;
        }
    }

    private static void captureEntities(LevelRenderer levelRenderer, LevelRenderState state,
                                        Minecraft minecraft, RenderTarget destination,
                                        List<EntityRenderState> entities) {
        Matrix4f projection = CombatantWorldMatrices.renderProjectionMatrix();
        if (projection == null) projection = new Matrix4f(RenderState.worldProjection);
        Matrix4f position = CombatantWorldMatrices.positionMatrix();
        Matrix4f captureView = position != null ? new Matrix4f(position) : new Matrix4f();
        if (position == null && minecraft.gameRenderer.mainCamera() != null) {
            captureView.rotation(minecraft.gameRenderer.mainCamera().rotation().conjugate(new Quaternionf()));
        }

        Matrix4f captureProjection = projection;
        FEATURE.withProjection(captureProjection, captureView, true, () -> {
            FEATURE.clearSubmits();
            try {
                WorldRenderContributions.beginEntityDepthCapture(destination);
                FEATURE.submitEntities((LevelRendererAccessor) levelRenderer, state, entities);
                FeatureTargetRenderer.render("combatant:entity-depth", FEATURE.dispatcher(), FEATURE.submits(),
                        destination.getColorTextureView(), destination.getDepthTextureView(),
                        FeatureTargetRenderer.Selection.DEPTH);
                FEATURE.endFrame();
                WorldRenderContributions.finishEntityDepthCapture(destination, captureView, captureProjection);
            } finally {
                try {
                    WorldRenderContributions.abortEntityDepthCapture();
                } finally {
                    FEATURE.clearSubmits();
                }
            }
        });
    }
}
