/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;
import combatant.client.render.engine.core.RenderPhase;
import static combatant.client.render.engine.renderer.ui.UiBlurResources.scaleBits;

public final class FrameBlurCacheEntry {
    public FrameBlurCacheEntry() {
    }
    long frameId = Long.MIN_VALUE;
    long blurRevision;
    RenderPhase phase = RenderPhase.NONE;
    @Nullable GpuTextureView sourceView;
    @Nullable GpuSampler sourceSampler;
    @Nullable GpuTextureView blurredView;
    @Nullable GpuSampler blurredSampler;
    int screenW;
    int screenH;
    int uiScaleBits;
    int blurQualityId;
    int blurOffsetBits;
    @Nullable UiBlurRegion region;

    public boolean matches(long blurRevision, long frameId,
                            RenderPhase phase,
                            @Nullable GpuTextureView sourceView,
                            @Nullable GpuSampler sourceSampler,
                            float screenW,
                            float screenH,
                            float uiScale,
                            UiBlurQuality blurQuality,
                            float offsetPx,
                            @Nullable UiBlurRegion requestedRegion) {
        UiBlurQuality quality = blurQuality != null ? blurQuality : UiBlurQuality.DEFAULT;
        return blurredView != null
                && blurredSampler != null
                && !blurredView.isClosed() && !blurredView.texture().isClosed()
                && this.blurRevision == blurRevision
                && this.frameId == frameId
                && this.phase == phase
                && this.sourceView == sourceView
                && this.sourceSampler == sourceSampler
                && this.screenW == Math.max(1, Math.round(screenW))
                && this.screenH == Math.max(1, Math.round(screenH))
                && this.uiScaleBits == scaleBits(uiScale)
                && this.blurQualityId == quality.id
                && this.blurOffsetBits == Float.floatToIntBits(Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX)
                && this.region != null
                && (requestedRegion == null || this.region.contains(requestedRegion));
    }

    public void set(long blurRevision, long frameId,
                     RenderPhase phase,
                     @Nullable GpuTextureView sourceView,
                     @Nullable GpuSampler sourceSampler,
                     @Nullable GpuTextureView blurredView,
                     @Nullable GpuSampler blurredSampler,
                     float screenW,
                     float screenH,
                     float uiScale,
                     UiBlurQuality blurQuality,
                     float offsetPx,
                     @Nullable UiBlurRegion region) {
        UiBlurQuality quality = blurQuality != null ? blurQuality : UiBlurQuality.DEFAULT;
        this.blurRevision = blurRevision;
        this.frameId = frameId;
        this.phase = phase != null ? phase : RenderPhase.NONE;
        this.sourceView = sourceView;
        this.sourceSampler = sourceSampler;
        this.blurredView = blurredView;
        this.blurredSampler = blurredSampler;
        this.screenW = Math.max(1, Math.round(screenW));
        this.screenH = Math.max(1, Math.round(screenH));
        this.uiScaleBits = scaleBits(uiScale);
        this.blurQualityId = quality.id;
        this.blurOffsetBits = Float.floatToIntBits(Float.isFinite(offsetPx) ? Math.max(0.0f, offsetPx) : UiBlurQuality.DEFAULT_OFFSET_PX);
        this.region = region;
    }

    public void clear() {
        frameId = Long.MIN_VALUE;
        blurRevision = 0L;
        phase = RenderPhase.NONE;
        sourceView = null;
        sourceSampler = null;
        blurredView = null;
        blurredSampler = null;
        screenW = 0;
        screenH = 0;
        uiScaleBits = 0;
        blurQualityId = 0;
        blurOffsetBits = 0;
        region = null;
    }
}
