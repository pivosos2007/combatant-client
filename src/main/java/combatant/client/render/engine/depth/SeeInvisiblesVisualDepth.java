/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.depth;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.SeeInvisibles;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.mixins.accessors.LevelRendererAccessor;
import combatant.client.render.ViewObstructionFadeState;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.renderer.FeatureTargetRenderer;
import combatant.client.render.iris.IrisRuntime;
import combatant.client.render.iris.IrisSceneDepth;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Late Combatant world effects are rendered after the vanilla/Iris translucent composite.
 * A translucent entity correctly does not write the scene depth, so those later effects
 * would otherwise appear ON TOP of an invisible player's translucent skin.
 *
 * Build a separate depth attachment for late world visuals: start with the real scene
 * depth and rasterize only SeeInvisibles players as opaque depth silhouettes. Neither
 * the scene depth nor the entity's real OIT/alpha-blended color pass is changed.
 * This is NOT an always-on player depth prepass in the world framebuffer.
 */
public final class SeeInvisiblesVisualDepth {
    private static final String TARGET_NAME = "seeinvisibles_visual_depth";
    private static final String PRE_TARGET_NAME = "seeinvisibles_pretranslucent_visual_depth";
    private static final DepthFeatureCapture FEATURE = new DepthFeatureCapture(TARGET_NAME);

    private static List<EntityRenderState> snapshot = List.of();
    private static TextureTarget visualTarget;
    private static TextureTarget preVisualTarget;
    private static boolean capturing;
    private static boolean active;
    private static boolean preActive;

    private SeeInvisiblesVisualDepth() { }

    public static void snapshot(List<EntityRenderState> entities) {
        clearPublishedDepth();
        SeeInvisibles setting = Modules.get(SeeInvisibles.class);
        if (setting == null || !setting.isEnabled() || setting.getInvisiblePlayerAlpha01() <= 0.0f
                || entities == null || entities.isEmpty()) {
            snapshot = List.of();
            return;
        }
        List<EntityRenderState> selected = new ArrayList<>();
        for (EntityRenderState state : entities) {
            // The auxiliary world-visual depth must also include ordinary vanilla
            // player geometry: PRE_DEPTH can precede the vanilla entity submission
            // on some render paths. This does not affect the entity's color pass.
            if (state instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState living
                    && living.entityType == net.minecraft.world.entity.EntityTypes.PLAYER
                    && (state instanceof ViewObstructionFadeState fade
                        && fade.combatant$isSeeInvisibleFadeActive()
                        || !living.isInvisible)) {
                selected.add(state);
            }
        }
        snapshot = selected.isEmpty() ? List.of() : List.copyOf(selected);
    }

    /** Late overlay depth must match the color attachment's sample count. */
    public static boolean needsSingleSampleTarget() {
        return !snapshot.isEmpty();
    }

    /** True only while submitting the auxiliary depth-only silhouettes, never the normal world. */
    public static boolean isCapturing() {
        return capturing;
    }

    public static void reset() {
        clearPublishedDepth();
        capturing = false;
        snapshot = List.of();
    }

    private static void clearPublishedDepth() {
        active = false;
        preActive = false;
        visualTarget = null;
        preVisualTarget = null;
    }

    /** Releases only Combatant-owned feature resources; targets belong to the framebuffer pool. */
    public static void releaseResources() {
        reset();
        FEATURE.release();
    }

    /** Called immediately before the late 3D world passes on BOTH vanilla and Iris. */
    public static void begin(RenderTarget colorTarget) {
        clearPublishedDepth();
        if (snapshot.isEmpty() || colorTarget == null || !live(colorTarget.getDepthTextureView())
                || !live(colorTarget.getColorTextureView())) return;
        if (colorTarget.width <= 0 || colorTarget.height <= 0) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameRenderer == null || mc.levelRenderer == null) return;

        try {
            capture(mc, colorTarget);
        } catch (RuntimeException | Error failure) {
            try {
                releaseResources();
            } catch (RuntimeException | Error cleanupFailure) {
                if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
            }
            if (failure instanceof Error fatal) throw fatal;
            DebugLog.warnOnChange("seeinvisibles.visual-depth.failed",
                    failure.getClass().getName() + ":" + failure.getMessage(),
                    "[SeeInvisibles] late visual depth failed: %s: %s",
                    failure.getClass().getSimpleName(), failure.getMessage());
        }
    }

    private static void capture(Minecraft mc, RenderTarget colorTarget) {
        GpuTextureView sourceDepth = IrisRuntime.isShaderpackRendererActive()
                ? IrisSceneDepth.mainDepthView() : colorTarget.getDepthTextureView();
        GpuTextureView sourcePreDepth = preTranslucentSourceFor(colorTarget);
        if (samples(colorTarget.getColorTextureView()) != 1) return;
        if (!canCopy(sourceDepth, colorTarget)) sourceDepth = null;
        if (!canCopy(sourcePreDepth, colorTarget)) sourcePreDepth = null;
        if (sourceDepth == null && sourcePreDepth == null) return;

        if (RenderSystem.getProjectionMatrixBuffer() == null || RenderSystem.getProjectionType() == null) return;
        Matrix4f projection = CombatantWorldMatrices.renderProjectionMatrix();
        if (projection == null) return;
        LevelRenderState worldState = ((LevelRendererAccessor) mc.levelRenderer).combatant$getWorldRenderState();
        if (worldState == null || worldState.cameraRenderState == null) return;

        TextureTarget main = copySceneDepth(TARGET_NAME, sourceDepth, colorTarget);
        TextureTarget pre = copySceneDepth(PRE_TARGET_NAME, sourcePreDepth, colorTarget);
        if (main == null && pre == null) return;
        if (!FEATURE.ensure(mc, CombatantRenderSystem.resources())) return;

        Matrix4f position = CombatantWorldMatrices.positionMatrix();
        Matrix4f captureView = position != null ? new Matrix4f(position) : new Matrix4f();
        if (position == null && mc.gameRenderer.mainCamera() != null)
            captureView.rotation(mc.gameRenderer.mainCamera().rotation().conjugate(new Quaternionf()));

        FEATURE.withProjection(projection, captureView, false, () -> {
            FEATURE.clearSubmits();
            try {
                capturing = true;
                try {
                    FEATURE.submitEntities((LevelRendererAccessor) mc.levelRenderer, worldState, snapshot);
                } finally {
                    capturing = false;
                }
                // Both policies reuse the same prepared feature frame.
                if (main != null && pre != null) {
                    FeatureTargetRenderer.renderDepthPair(TARGET_NAME, PRE_TARGET_NAME, FEATURE.dispatcher(),
                            FEATURE.submits(), main.getColorTextureView(), main.getDepthTextureView(),
                            pre.getColorTextureView(), pre.getDepthTextureView());
                } else {
                    TextureTarget single = main != null ? main : pre;
                    FeatureTargetRenderer.render(main != null ? TARGET_NAME : PRE_TARGET_NAME, FEATURE.dispatcher(),
                            FEATURE.submits(), single.getColorTextureView(), single.getDepthTextureView(),
                            FeatureTargetRenderer.Selection.DEPTH);
                }
            } finally {
                try {
                    FEATURE.clearSubmits();
                } finally {
                    FEATURE.endFrame();
                }
            }
        });
        // Only publish after submission and all state restoration have succeeded.
        visualTarget = main;
        preVisualTarget = pre;
        active = main != null;
        preActive = pre != null;
    }

    /**
     * Iris depthtex1 is the actual opaque (pre-water) scene depth; the Minecraft
     * main target depth copied at beginTranslucents is not always authoritative.
     * Copy it to our own render-attachment-capable target before drawing silhouettes.
     */
    private static GpuTextureView preTranslucentSourceFor(RenderTarget colorTarget) {
        if (IrisRuntime.isShaderpackRendererActive()) {
            GpuTextureView irisPre = IrisSceneDepth.preTranslucentDepthView();
            if (canCopy(irisPre, colorTarget)) return irisPre;
        }
        return PreTranslucentDepth.getDepthViewFor(colorTarget.getColorTextureView());
    }

    private static boolean canCopy(GpuTextureView source, RenderTarget colorTarget) {
        return live(source)
                && samples(source) == 1
                && source.texture().getWidth(0) == colorTarget.width
                && source.texture().getHeight(0) == colorTarget.height;
    }

    private static TextureTarget copySceneDepth(String name, GpuTextureView source, RenderTarget colorTarget) {
        if (source == null) return null;
        TextureTarget destination = CombatantRenderSystem.resources().persistentFramebuffer(
                name, colorTarget.width, colorTarget.height, true, name);
        if (destination == null || !live(destination.getDepthTextureView())
                || !live(destination.getColorTextureView()) || samples(destination.getDepthTextureView()) != 1
                || source.texture() == destination.getDepthTexture()) return null;
        if (destination.getDepthTexture().getFormat() != source.texture().getFormat()) {
            DebugLog.warnOnChange("seeinvisibles.visual-depth.format." + name,
                    source.texture().getFormat() + "/" + destination.getDepthTexture().getFormat(),
                    "[SeeInvisibles] source/destination depth formats differ for %s", name);
            return null;
        }
        try {
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                    source.texture(), destination.getDepthTexture(),
                    0, 0, 0, 0, 0, colorTarget.width, colorTarget.height);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(
                    destination.getColorTexture(), new Vector4f(0.0f));
            return destination;
        } catch (RuntimeException failure) {
            // Keep the other depth policy usable if just one source is unsupported.
            DebugLog.warnOnChange("seeinvisibles.visual-depth.copy." + name,
                    failure.getClass().getName() + ":" + failure.getMessage(),
                    "[SeeInvisibles] failed to copy %s depth: %s: %s", name,
                    failure.getClass().getSimpleName(), failure.getMessage());
            return null;
        }
    }

    /** PRE_DEPTH: water-independent opaque snapshot PLUS the invisible player's depth. */
    public static GpuTextureView preDepthViewFor(GpuTextureView colorView) {
        return preActive ? matchingDepth(preVisualTarget, colorView) : null;
    }

    private static GpuTextureView matchingDepth(TextureTarget target, GpuTextureView colorView) {
        if (!live(colorView) || target == null) return null;
        GpuTextureView depth = target.getDepthTextureView();
        return live(depth) && samples(depth) == samples(colorView)
                && depth.getWidth(0) == colorView.getWidth(0) && depth.getHeight(0) == colorView.getHeight(0)
                ? depth : null;
    }

    public static GpuTextureView depthViewFor(GpuTextureView colorView) {
        return active ? matchingDepth(visualTarget, colorView) : null;
    }

    public static void end() {
        clearPublishedDepth();
    }

    private static boolean live(GpuTextureView view) {
        return view != null && !view.isClosed() && !view.texture().isClosed();
    }

    private static int samples(GpuTextureView view) {
        if (view == null || view.texture() == null) return 1;
        return view.texture() instanceof IMsaaTexture texture && texture.combatant$isMsaa()
                ? texture.combatant$getSamples() : 1;
    }
}
