/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import java.util.List;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.hdr.HdrScene;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.postprocess.PostProcessBackendResourceOwner;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessExecutionPolicy;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.impl.TemporalMotionBlurBackend;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.uniform.impl.MotionBlurUniforms;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Motion-vector compute blur extracted from the latest ReimaginedVisual camera-post path. */
@ModuleInfo(id = "motionblur", displayName = "MotionBlur", category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.motionblur.description")
public final class MotionBlur extends Module implements PostProcessPass, PostProcessBackendResourceOwner, PostProcessManager.Owner {
    @Override
    public java.util.List<PostProcessPass> postProcessPasses() {
        return java.util.List.of(this);
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final TemporalMotionBlurBackend backend = new TemporalMotionBlurBackend();

    @SettingId("strength") private final NumberValue<Float> strength = new NumberValue<Float>("motionBlurStrength", 0.42f, 0.0f, 1.5f);
    @SettingId("max_pixels") private final NumberValue<Integer> maxPixels = new NumberValue<Integer>("motionBlurMaxPixels", 18, 0, 64);
    @SettingId("min_motion_pixels") private final NumberValue<Float> minMotionPixels = new NumberValue<Float>("motionBlurMinMotionPixels", 0.45f, 0.0f, 4.0f);
    @SettingId("shutter_scale") private final NumberValue<Float> shutterScale = new NumberValue<Float>("motionBlurShutterScale", 1.0f, 0.0f, 6.0f);
    @SettingId("samples") private final NumberValue<Integer> samples = new NumberValue<Integer>("motionBlurSamples", 12, 4, 32);
    @SettingId("depth_edge_protection") private final NumberValue<Float> depthEdgeProtection = new NumberValue<Float>("motionBlurDepthEdgeProtection", 1.0f, 0.0f, 4.0f);

    private final MotionBlurHistory history = new MotionBlurHistory();

    public static boolean isActiveStatic() {
        MotionBlur module = Modules.get(MotionBlur.class);
        return module != null && module.isActive();
    }

    @Override
    public boolean isActive() {
        return isEnabled() && strength.get() > 0.0001f
                && mc != null && mc.player != null && mc.level != null;
    }

    @Override public int getPriority() { return 4; }
    @Override public Phase getPhase() { return Phase.PRE_HAND; }

    @Override
    public boolean prefersStorageOutput(CombatantRhi rhi) {
        return isActive() && PostProcessExecutionPolicy.useCompute(rhi);
    }

    @Override
    public boolean supportsStorageFormat(GpuFormat format) {
        return TemporalMotionBlurBackend.supportsStorageFormat(format);
    }

    @Override
    public boolean render(PostProcessExecutionContext execution) {
        var frame = CombatantRenderSystem.currentContext();
        if (!isActive() || execution == null || execution.context() == null || frame == null) {
            history.invalidate();
            return false;
        }
        var context = execution.context();
        if (context.phase() != Phase.PRE_HAND || frame.phase() != RenderPhase.WORLD_POST_PRE_HAND) {
            DebugLog.warnOnce("motion-blur-phase",
                    "MotionBlur skipped: pass phase {} with frame phase {}", context.phase(), frame.phase());
            return false;
        }
        boolean hdrScene = HdrScene.active() && context.mainFramebuffer() == HdrScene.target();
        if (!hdrScene && context.mainFramebuffer() != mc.gameRenderer.mainRenderTarget()) {
            DebugLog.warnOnce("motion-blur-framebuffer",
                    "MotionBlur skipped: graph target is not the main render target or the HDR scene");
            return false;
        }
        if (!history.beginFrame(frame.frameId())) return false;

        // The graph publishes the matrices with its scene inputs. Do not mix in a later global capture.
        var matrices = context.worldMatrices();
        var storage = execution.destinationStorage();
        boolean useCompute = storage != null && !backend.isComputeBlocked() && backend.supported(execution.rhi(), storage);
        var destination = execution.destination();
        var cameraEntity = mc.getCameraEntity();
        if (!useCompute && (destination == null || execution.source() == null)) {
            DebugLog.warnOnce("motion-blur-destination-unavailable",
                    "MotionBlur skipped: neither storage nor raster destination available");
            history.invalidate();
            return false;
        }
        if (context.mainDepth() == null) {
            DebugLog.warnOnce("motion-blur-depth-unavailable", "MotionBlur skipped: main scene depth unavailable");
            history.invalidate();
            return false;
        }
        // The graph already resolves the world-stage depth for this phase (Iris capture, world
        // capture, or the main framebuffer before hands). Re-deriving that view here and matching
        // it by identity disabled the module whenever the selection differed or a view instance
        // was not shared, so only availability is checked.
        int width = context.width();
        int height = context.height();
        if (!sampledExtent(execution.source(), width, height)
                || !sampledExtent(context.mainDepth(), width, height)
                || (useCompute && (storage.descriptor().width() != width || storage.descriptor().height() != height))) {
            DebugLog.warnOnce("motion-blur-input-extent",
                    "MotionBlur skipped: scene inputs do not match single-sample extent {}x{}", width, height);
            history.invalidate();
            return false;
        }
        if (matrices == null || matrices.cameraPosition() == null || cameraEntity == null) {
            DebugLog.warnOnce("motion-blur-camera-unavailable", "MotionBlur skipped: primary camera capture unavailable");
            history.invalidate();
            return false;
        }

        var current = new MotionBlurHistory.Frame(frame.frameId(), mc.level, cameraEntity,
                mc.options.getCameraType(), execution.rhi(),
                MotionBlurHistory.sceneIdentity(context.mainColor().texture(), hdrScene),
                context.mainColor().texture().getFormat(), width, height, matrices);
        var previous = history.previousFor(current);
        if (previous == null) {
            // No valid temporal pair: seed the next frame without dispatching or advancing ping-pong.
            history.capture(current);
            return false;
        }
        Matrix4f currentView = matrices.copyPosition(new Matrix4f());
        Matrix4f currentProjection = current.rasterProjection();
        Matrix4f reprojectionView = previous.matrices().copyPosition(new Matrix4f());
        Matrix4f reprojectionProjection = current.reprojectionProjection(previous);
        Vec3 cameraDelta = matrices.cameraPosition().subtract(previous.matrices().cameraPosition());

        if (useCompute) {
            try {
                backend.render(
                        execution.rhi(), storage, execution.source(), context.mainDepth(),
                        currentView, currentProjection, reprojectionView, reprojectionProjection, cameraDelta, true,
                        strength.get(), maxPixels.get(), minMotionPixels.get(), shutterScale.get(), samples.get(),
                        depthEdgeProtection.get());
                history.capture(current);
                PostProcessExecutionPolicy.logComputeActive("motion-blur", "Motion Blur");
                return true;
            } catch (Throwable t) {
                if (backend.recordFailure(execution.rhi(), t)) {
                    DebugLog.warnOnce("motion-blur-resource-ownership",
                            "MotionBlur compute resource stale; falling back to raster pass", t);
                } else {
                    DebugLog.error("[Combatant] motion-vector MotionBlur compute path failed; falling back to raster pass", t);
                }
            }
        }

        if (destination == null) {
            history.invalidate();
            return false;
        }
        return renderRaster(execution, context.mainDepth(), destination, width, height,
                current, currentView, currentProjection, reprojectionView, reprojectionProjection, cameraDelta, hdrScene);
    }

    private boolean renderRaster(
            PostProcessExecutionContext execution,
            GpuTextureView depthView,
            GpuTextureView destination,
            int width,
            int height,
            MotionBlurHistory.Frame current,
            Matrix4f currentView,
            Matrix4f currentProjection,
            Matrix4f reprojectionView,
            Matrix4f reprojectionProjection,
            Vec3 cameraDelta,
            boolean hdrScene
    ) {
        try {
            FullScreenRenderer.ensureInit();
            Matrix4f invView = new Matrix4f(currentView).invert();
            Matrix4f invProj = new Matrix4f(currentProjection).invert();
            boolean zeroToOne = execution.rhi() != null && execution.rhi().capabilities().zeroToOneDepth();
            MotionBlurUniforms.update(
                    invView, invProj, reprojectionView, reprojectionProjection,
                    (float) cameraDelta.x, (float) cameraDelta.y, (float) cameraDelta.z,
                    width, height,
                    strength.get(), maxPixels.get(), minMotionPixels.get(), shutterScale.get(),
                    samples.get(), depthEdgeProtection.get(), zeroToOne);

            var pipeline = hdrScene ? ScreenEffectPipelines.MOTION_BLUR_HDR : ScreenEffectPipelines.MOTION_BLUR;
            FullScreenRenderer.begin("Combatant MotionBlur Raster")
                    .attachment(destination)
                    .pipeline(pipeline)
                    .uniform("MotionBlurRaster", MotionBlurUniforms.get())
                    .sampler("u_Texture", execution.source(), PostProcessManager.getSampler())
                    .sampler("u_Depth", depthView, PostProcessManager.getSampler())
                    .end();
            history.capture(current);
            return true;
        } catch (Throwable t) {
            history.invalidate();
            DebugLog.error("[Combatant] MotionBlur raster fallback failed", t);
            return false;
        }
    }

    private static boolean sampledExtent(GpuTextureView view, int width, int height) {
        return width > 0 && height > 0 && view != null && !view.isClosed() && !view.texture().isClosed()
                && (!(view.texture() instanceof IMsaaTexture msaa) || !msaa.combatant$isMsaa()
                        || msaa.combatant$getSamples() == 1)
                && view.getWidth(0) == width && view.getHeight(0) == height;
    }

    @Override public void onEnable() { backend.resetFailure(); history.reset(); }
    @Override public void onDisable() { backend.close(); history.reset(); }

    @Override
    public void releaseBackendResources(CombatantRhi owner) {
        backend.release(owner);
        history.reset();
    }
}
