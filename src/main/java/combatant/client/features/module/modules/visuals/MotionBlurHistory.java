/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.temporal.TemporalJitterSequence;
import org.joml.Matrix4f;
import org.joml.Vector2f;

/** A single primary scene's consecutive, immutable camera captures. Render-thread confined. */
final class MotionBlurHistory {
    private static final Object HDR_SCENE = new Object();
    private long lastAttemptedFrame = Long.MIN_VALUE;
    private Frame previous;

    record Frame(long frameId, Object world, Object cameraEntity, Object cameraType, Object backend,
                 Object sceneTarget, GpuFormat colorFormat, int width, int height,
                 CombatantWorldMatrices.Snapshot matrices) {
        Matrix4f rasterProjection() {
            return matrices.copyProjection(CombatantWorldMatrices.Projection.RENDER, new Matrix4f());
        }

        /** Apply the current raster's jitter to both UV endpoints, so the velocity contains
         * physical motion only. Depth still reconstructs through the actual raster projection. */
        Matrix4f reprojectionProjection(Frame prior) {
            Matrix4f stablePrevious = prior.matrices.copyProjection(
                    CombatantWorldMatrices.Projection.UNJITTERED_RENDER, new Matrix4f());
            return TemporalJitterSequence.apply(stablePrevious, matrices.copyJitterPixels(new Vector2f()),
                    width, height);
        }
    }

    /** HDR scene color is frame-transient; physical allocations are not temporal identities. */
    static Object sceneIdentity(Object colorTexture, boolean hdrScene) {
        return hdrScene ? HDR_SCENE : colorTexture;
    }

    boolean beginFrame(long frameId) {
        if (lastAttemptedFrame == frameId) return false;
        lastAttemptedFrame = frameId;
        return true;
    }

    Frame previousFor(Frame current) {
        Frame prior = previous;
        if (prior == null || prior.frameId() != current.frameId() - 1
                || prior.world() != current.world() || prior.cameraEntity() != current.cameraEntity()
                || prior.cameraType() != current.cameraType() || prior.backend() != current.backend()
                || prior.sceneTarget() != current.sceneTarget() || prior.colorFormat() != current.colorFormat()
                || prior.width() != current.width() || prior.height() != current.height()
                || current.matrices().cameraPosition().distanceToSqr(prior.matrices().cameraPosition()) >= 4096.0) {
            return null;
        }
        return prior;
    }

    void capture(Frame current) {
        previous = current;
    }

    void invalidate() {
        previous = null;
    }

    void reset() {
        invalidate();
        lastAttemptedFrame = Long.MIN_VALUE;
    }
}
