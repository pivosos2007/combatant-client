/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.RhiStats;

/**
 * Executes exact copies through the current RenderPearl device's command encoder.
 * Scaling, format conversion and resolves are refused rather than emulated here.
 */
public final class Blaze3dTextureBlitter implements TextureBlitter {
    private final RhiStats stats;

    public Blaze3dTextureBlitter(RhiStats stats) {
        this.stats = stats;
    }

    /**
     * {@inheritDoc}
     *
     * <p>A null request is refused; missing views or textures and same-texture transfers
     * are accepted as no-ops. The source must have copy-source usage and the destination
     * copy-destination usage. The encoder receives only the source view's base mip level;
     * both RenderPearl 26.3 encoders use that level for both textures. Callers must supply
     * matching base mip levels and in-bounds regions on the active device.
     * The GL encoder disables scissor testing; the Vulkan encoder records the copy
     * and a memory barrier without waiting for completion.
     *
     * @throws IllegalStateException if the GL encoder reports a copy error
     */
    @Override
    public boolean copy(RhiCopyRequest request) {
        if (request == null) return false;
        GpuTextureView src = request.source();
        GpuTextureView dst = request.destination();
        if (src == null || dst == null || src == dst) return true;
        GpuTexture srcTexture = src.texture();
        GpuTexture dstTexture = dst.texture();
        if (srcTexture == null || dstTexture == null || srcTexture == dstTexture) return true;
        RhiCopyPath path = RhiCopyPlanner.plan(request, null);
        if (path == RhiCopyPath.NO_OP) return true;
        if (path != RhiCopyPath.BACKEND_COPY) return false;
        RhiCopyRequest.Region sourceRegion = request.sourceRegion();
        RhiCopyRequest.Region destinationRegion = request.destinationRegion();
        if (sourceRegion == null || destinationRegion == null || request.scales()) return false;
        if (srcTexture.getFormat() != dstTexture.getFormat()) return false;
        if ((srcTexture.usage() & GpuTexture.USAGE_COPY_SRC) == 0) return false;
        if ((dstTexture.usage() & GpuTexture.USAGE_COPY_DST) == 0) return false;

        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                srcTexture,
                dstTexture,
                src.baseMipLevel(),
                destinationRegion.x(),
                destinationRegion.y(),
                sourceRegion.x(),
                sourceRegion.y(),
                sourceRegion.width(),
                sourceRegion.height()
        );
        stats.textureFastCopy();
        return true;
    }
}
