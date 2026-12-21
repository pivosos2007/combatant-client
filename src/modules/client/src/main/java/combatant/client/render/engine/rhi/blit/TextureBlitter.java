/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.blit;

import com.mojang.renderpearl.api.textures.GpuTextureView;

/**
 * Attempts texture transfers without a shader draw using the active rendering backend.
 * Views are borrowed; the caller retains resource ownership and must keep the textures valid
 * for the transfer. A successful return is not a GPU-completion signal.
 */
public interface TextureBlitter {
    /**
     * Attempts the requested transfer on the active rendering backend.
     * Backend errors may propagate; a boolean result does not report asynchronous GPU completion.
     * A failure does not guarantee that the destination contents were preserved.
     *
     * @param request the transfer description, with live views, valid regions and matching usage flags
     * @return {@code true} if handled, including an accepted no-op; {@code false} if the backend
     *         refuses the transfer or reports a detected copy error
     */
    boolean copy(RhiCopyRequest request);

    /**
     * Attempts a full-view transfer with nearest filtering and no material conversion.
     * Differing extents may cause the backend to refuse the request.
     *
     * @param src the borrowed source view
     * @param dst the borrowed destination view
     * @return the handling result of {@link #copy(RhiCopyRequest)}, including accepted no-ops
     */
    default boolean copyFast(GpuTextureView src, GpuTextureView dst) {
        return copy(RhiCopyRequest.exact(src, dst));
    }
}
