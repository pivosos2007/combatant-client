/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.rhi.RhiColorReplay;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiSpatialFilterScale;
import combatant.client.util.logging.DebugLog;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;

/**
 * Render-thread preparation of the spatial backdrop for an existing ordered blur draw.
 * Owns no source capture: the batcher supplies the selected current target or captured
 * scene after flushing every earlier writer. The shared multiscale solver reads that
 * source into independent frame scratch, with constant edge extension for scene RGB.
 * Only the original captured-world domain can reuse the last complete result; ordered
 * current-target reads never reuse across draw boundaries.
 */
final class UiSpatialBackdropPass {
    private static @Nullable Cache last;

    private UiSpatialBackdropPass() {}

    /** Borrowed result and number of submitted fullscreen preparation draws. */
    record Prepared(GpuTextureView view, int draws) {}

    /** Full-frame coverage makes the exact logical/physical extent part of the key. */
    private record Key(long frame, long revision, GpuTextureView source, UiContentBlur filter,
                       UiContentBlur.Resolved resolved, int width, int height) {}

    private record Cache(Key key, GpuTextureView view) {}

    /** Drop the borrowed handles before frame-pool reuse and on backend replacement. */
    static void clear() { last = null; }

    /**
     * Resolves one scene-only filter from the live viewport. No scratch writes occur before
     * source and target admission. The result remains readable until the next spatial
     * backdrop preparation; callers must flush its consumers before that operation.
     *
     * @param source selected immutable capture or current attachment at the flushed boundary
     * @param destination primary attachment that will consume the result
     * @param replay optional live secondary attachment protected from scratch aliasing
     * @param filter active logical spatial parameters
     * @param captured whether the requested source is the captured scene
     * @return prepared independent view, or null if the source/viewport contract cannot be admitted
     */
    static @Nullable Prepared prepare(GpuTextureView source, GpuTextureView destination,
                                      @Nullable GpuTextureView replay, UiContentBlur filter, boolean captured) {
        if (!filter.active()) return null;
        var viewport = UiNativeClip.compatibleViewport();
        if (viewport == null || !UiNativeClip.compatibleTarget(source, viewport, null)
                || !UiNativeClip.compatibleTarget(destination, viewport, null)
                || source.baseMipLevel() != 0 || destination.baseMipLevel() != 0
                || (captured && (RhiColorReplay.sharesTexture(source, destination)
                        || RhiColorReplay.sharesTexture(source, replay)))) {
            DebugLog.warnOnce("ui.spatial-backdrop.layout", "Spatial backdrop requires a full-size RGBA8 screen viewport");
            return null;
        }
        int width = source.getWidth(0), height = source.getHeight(0);
        UiContentBlur.Resolved resolved;
        try {
            resolved = filter.resolve(width, height, viewport.width(), viewport.height());
        } catch (IllegalArgumentException ex) {
            DebugLog.warnOnce("ui.spatial-backdrop.support", "Spatial backdrop support is outside the shared filter contract");
            return null;
        }
        boolean reusable = captured && UiBlurResources.isCapturedWorldSource(source) && UiBlurResources.isWorldSourceReady();
        long frame = UiBlurResources.currentFrameId();
        var key = reusable && frame != Long.MIN_VALUE
                ? new Key(frame, UiBlurResources.blurRevision(source), source, filter, resolved, width, height)
                : null;
        var cached = last;
        if (key != null && cached != null && cached.key().source() == source && key.equals(cached.key())
                && RhiColorReplay.canSample(destination, cached.view())
                && (replay == null || RhiColorReplay.canSample(replay, cached.view())))
            return new Prepared(cached.view(), 0);

        // A new execution reuses the same named slots even if the previous source differs.
        clear();
        int count = UiContentBlurPass.scratchCount(filter);
        var scratch = new ArrayList<GpuTextureView>(count);
        for (int i = 0; i < count; i++) {
            var target = CombatantRenderSystem.resources().frameTransient(descriptor(width, height, i));
            if (target == null) throw new IllegalStateException("Spatial backdrop scratch unavailable");
            var view = target.getColorTextureView();
            UiSurfaceCompositor.requireIndependentSample(view);
            if (!RhiColorReplay.canSample(destination, view)
                    || (replay != null && !RhiColorReplay.canSample(replay, view)))
                throw new IllegalStateException("Spatial backdrop scratch aliases a live consumer attachment");
            scratch.add(view);
        }

        // Source reads must not inherit the consumer's scissor or analytic clip.
        var result = new GpuTextureView[1];
        UiSpatialClip.unclipped(() -> result[0] = UiContentBlurPass.render(source, scratch, filter, resolved, true));
        var output = result[0];
        if (key != null) last = new Cache(key, output);
        return new Prepared(output, passCount(filter, resolved, width, height));
    }

    /** Distinct from content/energy and all scalar blur/capture slots. */
    static TransientTargetDescriptor descriptor(int width, int height, int slot) {
        return new TransientTargetDescriptor("ui-backdrop-field-" + slot, width, height, false,
                GpuFormat.RGBA8_UNORM, 1, TransientTargetDescriptor.Lifetime.FRAME, "UiSpatialBackdropPass");
    }

    private static int passCount(UiContentBlur filter, UiContentBlur.Resolved resolved, int width, int height) {
        var support = resolved.support();
        int draws = levelPasses(width, height, support.radiusX(), support.radiusY(), 1f);
        if (!filter.constant()) return draws + levelPasses(width, height, support.radiusX(), support.radiusY(), .25f)
                + levelPasses(width, height, support.radiusX(), support.radiusY(), .5f) + 1;
        return draws + (filter.strengthConstant() && filter.constantStrength() == 1f ? 0 : 1);
    }

    private static int levelPasses(int width, int height, float x, float y, float fraction) {
        return axisPasses(width, x * fraction) + axisPasses(height, y * fraction);
    }

    private static int axisPasses(int extent, float support) {
        int reduced = UiSpatialFilterScale.reducedExtent(extent, support);
        if (reduced == extent) return 1;
        int draws = 2; // bounded Gaussian and reconstruction
        while (extent > reduced) {
            extent = UiSpatialFilterScale.halfExtent(extent);
            draws++;
        }
        return draws;
    }
}
