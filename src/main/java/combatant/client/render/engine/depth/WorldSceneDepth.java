/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.depth;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.util.logging.DebugLog;

/**
 * Persistent copy of the depth buffers that vanilla composes through its world transparency
 * frame graph. The copy is taken by a vanilla FramePass after transparency composition has
 * been scheduled, so DoF samples the same scene-stage depth that contributed to final world
 * color instead of relying on a single late main depth attachment.
 */
public enum WorldSceneDepth {
    ;
    private static final Stage MAIN = new Stage("main", "combatant-world-scene-depth-main");
    private static final Stage TRANSLUCENT = new Stage("translucent", "combatant-world-scene-depth-translucent");
    private static final Stage ITEM_ENTITY = new Stage("item_entity", "combatant-world-scene-depth-item-entity");
    private static final Stage PARTICLES = new Stage("particles", "combatant-world-scene-depth-particles");
    private static final Stage WEATHER = new Stage("weather", "combatant-world-scene-depth-weather");
    private static final Stage CLOUDS = new Stage("clouds", "combatant-world-scene-depth-clouds");

    private static int width = -1;
    private static int height = -1;
    private static long frameSerial;
    private static boolean valid;

    public static void beginFrame(int w, int h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        frameSerial++;
        valid = false;
        MAIN.reset();
        TRANSLUCENT.reset();
        ITEM_ENTITY.reset();
        PARTICLES.reset();
        WEATHER.reset();
        CLOUDS.reset();
    }

    public static void captureMain(RenderTarget source) {
        valid |= MAIN.capture(source, width, height);
    }

    /** Supplies a missing world-depth snapshot before hand rendering, without replacing an
     * already published capture of the same frame and extent. The source must still contain world depth. */
    public static boolean captureResolvedMain(RenderTarget source) {
        if (source == null || source.width <= 0 || source.height <= 0) return false;
        int w = source.width;
        int h = source.height;
        if (width == w && height == h && MAIN.hasDepth()) return true;
        if (width != w || height != h) {
            width = w;
            height = h;
        }
        boolean captured = MAIN.capture(source, width, height);
        valid |= captured;
        return captured;
    }

    public static void captureTranslucent(RenderTarget source) {
        valid |= TRANSLUCENT.capture(source, width, height);
    }

    public static void captureItemEntity(RenderTarget source) {
        valid |= ITEM_ENTITY.capture(source, width, height);
    }

    public static void captureParticles(RenderTarget source) {
        valid |= PARTICLES.capture(source, width, height);
    }

    public static void captureWeather(RenderTarget source) {
        valid |= WEATHER.capture(source, width, height);
    }

    public static void captureClouds(RenderTarget source) {
        valid |= CLOUDS.capture(source, width, height);
    }

    public static boolean isValid() {
        return valid && (hasMain() || hasTranslucent() || hasItemEntity() || hasParticles() || hasWeather() || hasClouds());
    }

    public static long frameSerial() {
        return frameSerial;
    }

    public static int width() {
        return width;
    }

    public static int height() {
        return height;
    }

    public static boolean hasMain() {
        return MAIN.hasDepth();
    }

    public static boolean hasTranslucent() {
        return TRANSLUCENT.hasDepth();
    }

    public static boolean hasItemEntity() {
        return ITEM_ENTITY.hasDepth();
    }

    public static boolean hasParticles() {
        return PARTICLES.hasDepth();
    }

    public static boolean hasWeather() {
        return WEATHER.hasDepth();
    }

    public static boolean hasClouds() {
        return CLOUDS.hasDepth();
    }

    public static GpuTextureView mainDepthView() {
        return MAIN.depthView();
    }

    public static GpuTextureView translucentDepthView() {
        return TRANSLUCENT.depthView();
    }

    public static GpuTextureView itemEntityDepthView() {
        return ITEM_ENTITY.depthView();
    }

    public static GpuTextureView particlesDepthView() {
        return PARTICLES.depthView();
    }

    public static GpuTextureView weatherDepthView() {
        return WEATHER.depthView();
    }

    public static GpuTextureView cloudsDepthView() {
        return CLOUDS.depthView();
    }

    public static void reset() {
        valid = false;
        MAIN.reset();
        TRANSLUCENT.reset();
        ITEM_ENTITY.reset();
        PARTICLES.reset();
        WEATHER.reset();
        CLOUDS.reset();
    }

    /** A capture belongs to the logical render frame, not the lifetime of a pooled texture. */
    record CaptureStamp(long frameId, int width, int height) {
        boolean matches(long currentFrameId, int currentWidth, int currentHeight) {
            return frameId != Long.MIN_VALUE && frameId == currentFrameId
                    && width > 0 && height > 0 && width == currentWidth && height == currentHeight;
        }
    }

    private static long currentFrameId() {
        var frame = CombatantRenderSystem.currentContext();
        return frame != null ? frame.frameId() : Long.MIN_VALUE;
    }

    private static boolean liveExtent(GpuTextureView view, int w, int h) {
        return view != null && !view.isClosed() && !view.texture().isClosed()
                && view.getWidth(0) == w && view.getHeight(0) == h;
    }

    private static final class Stage {
        private final String stageName;
        private final String framebufferName;
        private TextureTarget depthCopy;
        private CaptureStamp stamp;

        private Stage(String stageName, String framebufferName) {
            this.stageName = stageName;
            this.framebufferName = framebufferName;
        }

        private boolean capture(RenderTarget source, int w, int h) {
            reset();
            long frameId = currentFrameId();
            GpuTextureView sourceView = source != null ? source.getDepthTextureView() : null;
            if (frameId == Long.MIN_VALUE || source == null || w <= 0 || h <= 0
                    || source.width != w || source.height != h || !liveExtent(sourceView, w, h)) {
                DebugLog.warnOnce("world-scene-depth.input." + stageName,
                        "[WorldSceneDepth] {} capture rejected: no live world-frame depth at {}x{}", stageName, w, h);
                return false;
            }

            try {
                TextureTarget target = CombatantRenderSystem.resources().persistentFramebuffer(
                        framebufferName,
                        w,
                        h,
                        true,
                        "WorldSceneDepth:" + stageName
                );
                GpuTextureView targetView = target != null ? target.getDepthTextureView() : null;
                if (!liveExtent(targetView, w, h) || targetView.texture() == sourceView.texture()
                        || (targetView.texture() instanceof IMsaaTexture msaaTarget && msaaTarget.combatant$isMsaa())) {
                    DebugLog.warnOnce("world-scene-depth.target." + stageName,
                            "[WorldSceneDepth] {} capture rejected: incompatible resolved target at {}x{}", stageName, w, h);
                    return false;
                }

                boolean captured;
                boolean msaa = sourceView.texture() instanceof IMsaaTexture texture && texture.combatant$isMsaa();
                if (msaa) {
                    if (CombatantRenderSystem.rhi().msaa().supportsDepthSnapshotResolve()) {
                        captured = CombatantRenderSystem.rhi().msaa().resolveDepthSnapshot(sourceView, targetView);
                    } else {
                        captured = CombatantRenderSystem.rhi().msaa().resolve(source, target, false, true);
                    }
                } else {
                    target.copyDepthFrom(source);
                    captured = true;
                }
                if (!captured) {
                    DebugLog.warnOnce("world-scene-depth.resolve." + stageName,
                            "[WorldSceneDepth] {} MSAA depth resolve failed at {}x{}", stageName, w, h);
                    return false;
                }
                depthCopy = target;
                stamp = new CaptureStamp(frameId, w, h);
                return true;
            } catch (RuntimeException | LinkageError failure) {
                DebugLog.warnOnce("world-scene-depth.capture." + stageName,
                        "[WorldSceneDepth] {} capture failed at {}x{}", stageName, w, h, failure);
                return false;
            }
        }

        private boolean hasDepth() {
            return stamp != null && depthCopy != null && stamp.matches(currentFrameId(), width, height)
                    && liveExtent(depthCopy.getDepthTextureView(), width, height);
        }

        private GpuTextureView depthView() {
            return hasDepth() ? depthCopy.getDepthTextureView() : null;
        }

        private void reset() {
            stamp = null;
            depthCopy = null;
        }
    }
}
