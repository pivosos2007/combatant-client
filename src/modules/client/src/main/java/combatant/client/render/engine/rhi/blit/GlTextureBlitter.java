/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

import combatant.client.mixininterface.IGlTextureAccess;
import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.rhi.backend.gl.GlValidation;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL43C;

/**
 * Executes admitted raw OpenGL image copies or delegates to the command-encoder blitter.
 * The raw path requires the active GL context and uses the mip level of each view independently.
 */
public final class GlTextureBlitter implements TextureBlitter {
    private final RhiStats stats;
    private final Blaze3dTextureBlitter baseline;

    public GlTextureBlitter(RhiStats stats) {
        this.stats = stats;
        this.baseline = new Blaze3dTextureBlitter(stats);
    }

    /**
     * {@inheritDoc}
     *
     * <p>The planner's no-op classification is accepted, including a null request. Non-raw
     * paths and non-GL texture objects are delegated. Raw copies require copy usage on both
     * textures, present regions and equal extents. A detected GL error returns {@code false}
     * without retrying the command-encoder path. When error checking is disabled, successful
     * return means only that the GL call returned; no error query or completion wait is performed.
     */
    @Override
    public boolean copy(RhiCopyRequest request) {
        RhiCopyPath path = RhiCopyPlanner.plan(request, RhiCapabilities.current());
        if (path == RhiCopyPath.NO_OP) return true;
        if (path != RhiCopyPath.GL_COPY_IMAGE) return baseline.copy(request);

        GpuTexture source = request.source().texture();
        GpuTexture destination = request.destination().texture();
        if (!(source instanceof IGlTextureAccess sourceGl) || !(destination instanceof IGlTextureAccess destinationGl)) {
            return baseline.copy(request);
        }
        if ((source.usage() & GpuTexture.USAGE_COPY_SRC) == 0
                || (destination.usage() & GpuTexture.USAGE_COPY_DST) == 0) return false;
        RhiCopyRequest.Region src = request.sourceRegion();
        RhiCopyRequest.Region dst = request.destinationRegion();
        if (src == null || dst == null || request.scales()) return false;

        if (GlValidation.errorsEnabled()) GlStateManager.clearGlErrors();
        // Multisampled textures must be addressed by GL_TEXTURE_2D_MULTISAMPLE, never GL_TEXTURE_2D.
        int sourceTarget = request.sourceSamples() > 1 ? GL32C.GL_TEXTURE_2D_MULTISAMPLE : GL11C.GL_TEXTURE_2D;
        int destinationTarget = request.destinationSamples() > 1 ? GL32C.GL_TEXTURE_2D_MULTISAMPLE : GL11C.GL_TEXTURE_2D;
        GL43C.glCopyImageSubData(
                sourceGl.combatant$glTextureId(), sourceTarget, request.source().baseMipLevel(), src.x(), src.y(), 0,
                destinationGl.combatant$glTextureId(), destinationTarget, request.destination().baseMipLevel(), dst.x(), dst.y(), 0,
                src.width(), src.height(), 1
        );
        if (GlValidation.errorsEnabled() && GL11C.glGetError() != 0) return false;
        stats.textureFastCopy();
        stats.textureGlCopyImage();
        return true;
    }
}
