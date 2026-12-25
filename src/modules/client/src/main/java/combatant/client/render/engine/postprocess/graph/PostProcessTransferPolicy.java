/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess.graph;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.RhiColorReplay;
import org.jetbrains.annotations.Nullable;

/**
 * Admission rules for reading the scene target directly and exporting the final post-process
 * result without an intermediate ping-pong endpoint. Checks are metadata-only and do not assert
 * GPU completion or native identity beyond the borrowed views.
 */
final class PostProcessTransferPolicy {
    private PostProcessTransferPolicy() {
    }

    static boolean canReadMainDirectly(@Nullable GpuTextureView mainColor, boolean multisampled) {
        return !multisampled && usableBaseView(mainColor, GpuTexture.USAGE_TEXTURE_BINDING);
    }

    static boolean canWriteMainDirectly(@Nullable GpuTextureView mainColor,
                                        @Nullable GpuTextureView source,
                                        boolean multisampled) {
        return !multisampled && source != null
                && usableBaseView(mainColor, GpuTexture.USAGE_RENDER_ATTACHMENT)
                && !RhiColorReplay.sharesTexture(mainColor, source);
    }

    static boolean usesStorageOutput(@Nullable PostProcessPass pass,
                                     @Nullable CombatantRhi rhi,
                                     @Nullable GpuFormat format) {
        if (pass == null || format == null) return false;
        return pass.supportsStorageFormat(format) && pass.prefersStorageOutput(rhi);
    }

    static boolean shouldRedirectDestination(int passIndex,
                                             int passCount,
                                             boolean hasStorageDestination,
                                             @Nullable GpuTextureView mainColor,
                                             @Nullable GpuTextureView source,
                                             boolean multisampled) {
        return passIndex == passCount - 1
                && !hasStorageDestination
                && canWriteMainDirectly(mainColor, source, multisampled);
    }

    static boolean shouldCopyFinalColor(boolean resultInMain,
                                        @Nullable GpuTextureView finalColor,
                                        @Nullable GpuTextureView mainColor) {
        return !resultInMain
                && RhiColorReplay.isLive(finalColor)
                && RhiColorReplay.isLive(mainColor)
                && !RhiColorReplay.sharesTexture(finalColor, mainColor);
    }

    private static boolean usableBaseView(@Nullable GpuTextureView view, int requiredUsage) {
        if (!RhiColorReplay.isLive(view)) return false;
        if ((view.texture().usage() & requiredUsage) == 0) return false;
        return view.baseMipLevel() == 0 && view.getWidth(0) > 0 && view.getHeight(0) > 0;
    }
}
