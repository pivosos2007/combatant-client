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

/** Physical texture identity and load-only replay compatibility shared by native and ordinary UI. */
public final class RhiColorReplay {
    private RhiColorReplay() {}

    public static boolean sharesTexture(@Nullable GpuTextureView first, @Nullable GpuTextureView second) {
        return first != null && second != null
                && (first == second || (first.texture() != null && first.texture() == second.texture()));
    }

    public static boolean isLive(@Nullable GpuTextureView view) {
        if (view == null || view.isClosed()) return false;
        var texture = view.texture();
        return texture != null && !texture.isClosed();
    }

    /** Conservative whole-image feedback exclusion, even for different views or mip levels. */
    public static boolean canSample(@Nullable GpuTextureView target, @Nullable GpuTextureView source) {
        return isLive(target) && isLive(source) && !sharesTexture(target, source);
    }

    public static boolean compatible(@Nullable GpuTextureView primary, @Nullable GpuTextureView replay) {
        if (!isLive(primary) || !isLive(replay)) return false;
        return sameLayout(primary.getWidth(0), primary.getHeight(0), samples(primary), primary.texture().getFormat(),
                replay.getWidth(0), replay.getHeight(0), samples(replay), replay.texture().getFormat());
    }

    static boolean sameLayout(int width, int height, int samples, GpuFormat format,
                              int replayWidth, int replayHeight, int replaySamples, GpuFormat replayFormat) {
        return width > 0 && height > 0 && samples > 0 && format != null
                && width == replayWidth && height == replayHeight && samples == replaySamples && format == replayFormat;
    }

    private static int samples(GpuTextureView view) {
        return view.texture() instanceof IMsaaTexture msaa ? msaa.combatant$getSamples() : 1;
    }

    /** Null denotes no requested replay; a compatible alias denotes an already written destination. */
    public static @Nullable GpuTextureView distinctTarget(GpuTextureView primary, @Nullable GpuTextureView replay) {
        if (replay == null) return null;
        if (!compatible(primary, replay)) throw new IllegalStateException("Incompatible color replay target layout");
        return sharesTexture(primary, replay) ? null : replay;
    }
}
