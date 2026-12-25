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
import net.minecraft.client.Minecraft;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.util.logging.DebugLog;

/**
 * Captures the main framebuffer depth BEFORE translucent layers.
 * Used to render custom geometry above liquids while still depth-testing vs solids.
 */
public enum PreTranslucentDepth {
    ;
    private static TextureTarget depthCopy;
    private static boolean captured;
    private static long capturedFrameId = Long.MIN_VALUE;

    public static void captureFrom(RenderTarget source) {
        reset();
        if (source == null || source.getDepthTexture() == null) return;
        int w = source.width;
        int h = source.height;
        if (w <= 0 || h <= 0) return;

        try {
            ensureResolvedDepthCopy(w, h);
            if (depthCopy == null || depthCopy.getDepthTextureView() == null) return;
            depthCopy.copyDepthFrom(source);
            captured = true;
            capturedFrameId = currentFrameId();
        } catch (RuntimeException failure) {
            DebugLog.warnOnChange("pre-translucent-depth.capture.failed",
                    failure.getClass().getName() + ":" + failure.getMessage(),
                    "[PreTranslucentDepth] capture failed: %s: %s",
                    failure.getClass().getSimpleName(), failure.getMessage());
        }
    }

    public static void capture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        RenderTarget fb = mc.gameRenderer.mainRenderTarget();
        if (fb == null) return;
        captureFrom(fb);
    }

    public static boolean hasCapturedThisFrame() {
        return capturedFrameId == currentFrameId() && captured && hasLiveResolvedDepth();
    }

    public static GpuTextureView getDepthView() {
        if (hasCapturedThisFrame()) {
            return depthCopy.getDepthTextureView();
        }
        return WorldSceneDepth.mainDepthView();
    }

    public static GpuTextureView getCapturedDepthView() {
        return hasCapturedThisFrame() ? depthCopy.getDepthTextureView() : null;
    }

    public static void reset() {
        depthCopy = null;
        captured = false;
        capturedFrameId = Long.MIN_VALUE;
    }

    /** Invalidates published captures. */
    public static void releaseResources() {
        reset();
    }

    private static boolean live(GpuTextureView view) {
        return view != null && !view.isClosed() && !view.texture().isClosed();
    }

    private static boolean hasLiveResolvedDepth() {
        return depthCopy != null && live(depthCopy.getDepthTextureView());
    }

    private static long currentFrameId() {
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        return context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
    }

    private static void ensureResolvedDepthCopy(int w, int h) {
        depthCopy = CombatantRenderSystem.resources().persistentFramebuffer(
                "combatant-pretrans-depth",
                w,
                h,
                true,
                "PreTranslucentDepth"
        );
    }
}
