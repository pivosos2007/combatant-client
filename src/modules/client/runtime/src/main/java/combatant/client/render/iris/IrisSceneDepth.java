/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.iris;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.irisshaders.iris.targets.RenderTargets;

/** Managed views of Iris-owned scene depth. The backing textures are never owned by Combatant. */
public enum IrisSceneDepth {
    ;
    private static final DepthView MAIN = new DepthView();
    private static final DepthView PRE_TRANSLUCENT = new DepthView();
    private static final DepthView PRE_HAND = new DepthView();
    private static RenderTargets owner;
    private static boolean valid;

    public static void capture(RenderTargets targets) {
        RenderSystem.assertOnRenderThread();
        valid = false;
        if (targets == null) return;
        if (owner != targets) {
            releaseViews();
            owner = targets;
        }
        MAIN.update(targets.getDepthTexture());
        PRE_TRANSLUCENT.update(targets.getDepthTextureNoTranslucents());
        PRE_HAND.update(targets.getDepthTextureNoHand());
        valid = MAIN.liveView() != null;
    }

    public static void resetFrame() {
        valid = false;
    }

    /** The destroy callback belongs to one Iris pipeline, not the current global capture. */
    public static void shutdown(RenderTargets targets) {
        if (owner == null || owner != targets) return;
        releaseViews();
    }

    private static void releaseViews() {
        valid = false;
        owner = null;
        // Iris owns the image lifetime. Release our wrappers at its lifecycle boundary rather
        // than enqueueing them behind an unrelated Combatant backend's fence.
        try {
            MAIN.release();
        } finally {
            try {
                PRE_TRANSLUCENT.release();
            } finally {
                PRE_HAND.release();
            }
        }
    }

    public static boolean isValid() {
        return valid && MAIN.liveView() != null;
    }

    public static GpuTextureView mainDepthView() {
        return isValid() ? MAIN.liveView() : null;
    }

    /**
     * Writable attachment for the imported opaque G-buffer insertion point. Callers may only use
     * this while Iris is still before translucents; all postprocess consumers treat the same view
     * as read-only.
     */
    public static GpuTextureView importedGeometryDepthAttachment() {
        return mainDepthView();
    }

    public static GpuTextureView preTranslucentDepthView() {
        return isValid() ? PRE_TRANSLUCENT.liveView() : null;
    }

    public static GpuTextureView preHandDepthView() {
        return isValid() ? PRE_HAND.liveView() : null;
    }

    /** One wrapper per depth policy; the wrapped image is borrowed from RenderTargets. */
    private static final class DepthView {
        private GpuTextureView view;

        GpuTextureView liveView() {
            return view != null && !view.isClosed() && !view.texture().isClosed() ? view : null;
        }

        void update(GpuTexture nextTexture) {
            GpuTextureView current = liveView();
            if (current != null && current.texture() == nextTexture) return;
            release();
            if (nextTexture != null && !nextTexture.isClosed()) {
                view = RenderSystem.getDevice().createTextureView(nextTexture);
            }
        }

        void release() {
            GpuTextureView previous = view;
            view = null;
            if (previous != null && !previous.isClosed()) previous.close();
        }
    }
}
