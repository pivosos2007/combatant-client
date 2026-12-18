/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.mixininterface.IMsaaTexture;
import org.jetbrains.annotations.Nullable;

/**
 * Shared load-only color replay admission based on view/texture object identity and attachment
 * layout. These predicates do not establish native allocation identity, device affinity, GPU
 * completion, or the absence of other read/write hazards. No resource is retained by a check.
 */
public final class RhiColorReplay {
    private RhiColorReplay() {}

    /**
     * @param first first view, possibly null
     * @param second second view, possibly null
     * @return true for the same non-null view or the same non-null texture object, without checking closure
     */
    public static boolean sharesTexture(@Nullable GpuTextureView first, @Nullable GpuTextureView second) {
        return first != null && second != null
                && (first == second || (first.texture() != null && first.texture() == second.texture()));
    }

    /**
     * @param view view to inspect, possibly null
     * @return whether both the view and its texture exist and report not closed; a point-in-time check
     */
    public static boolean isLive(@Nullable GpuTextureView view) {
        if (view == null || view.isClosed()) return false;
        var texture = view.texture();
        return texture != null && !texture.isClosed();
    }

    /**
     * Conservatively excludes sampling the target texture, even through different mip views.
     * This is not a general resource-alias or synchronization test.
     * @param target borrowed destination view
     * @param source borrowed sampled view
     * @return true if both are live and do not share the recognized texture identity
     */
    public static boolean canSample(@Nullable GpuTextureView target, @Nullable GpuTextureView source) {
        return isLive(target) && isLive(source) && !sharesTexture(target, source);
    }

    /**
     * @param primary original target view
     * @param replay candidate replay view
     * @return true if both are live and have equal positive base-view dimensions, sample count
     *         and format; identity equality is permitted
     */
    public static boolean compatible(@Nullable GpuTextureView primary, @Nullable GpuTextureView replay) {
        if (!isLive(primary) || !isLive(replay)) return false;
        return sameLayout(primary.getWidth(0), primary.getHeight(0), samples(primary), primary.texture().getFormat(),
                replay.getWidth(0), replay.getHeight(0), samples(replay), replay.texture().getFormat());
    }

    /** Compares attachment metadata only; dimensions and sample counts are pixel extents and multiplicities. */
    static boolean sameLayout(int width, int height, int samples, GpuFormat format,
                              int replayWidth, int replayHeight, int replaySamples, GpuFormat replayFormat) {
        return width > 0 && height > 0 && samples > 0 && format != null
                && width == replayWidth && height == replayHeight && samples == replaySamples && format == replayFormat;
    }

    private static int samples(GpuTextureView view) {
        return view.texture() instanceof IMsaaTexture msaa ? msaa.combatant$getSamples() : 1;
    }

    /**
     * Selects a distinct compatible destination. A compatible texture alias is treated as an
     * already written destination, including when its view differs. This does not execute a replay.
     * @param primary original target; only inspected if replay is non-null
     * @param replay requested target, or null to disable replay
     * @return the borrowed replay view, or null for no replay or a recognized alias
     * @throws IllegalStateException if a requested replay has an incompatible or closed target
     */
    public static @Nullable GpuTextureView distinctTarget(GpuTextureView primary, @Nullable GpuTextureView replay) {
        if (replay == null) return null;
        if (!compatible(primary, replay)) throw new IllegalStateException("Incompatible color replay target layout");
        return sharesTexture(primary, replay) ? null : replay;
    }
}
