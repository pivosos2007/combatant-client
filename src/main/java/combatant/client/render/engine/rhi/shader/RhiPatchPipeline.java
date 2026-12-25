/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Owned native graphics pipeline handle. Native implementations share this interface
 * between tessellated patches and triangles. Draw commands borrow it without retaining it.
 * Use only with the originating device/backend and keep it open through command recording.
 */
public interface RhiPatchPipeline extends AutoCloseable {
    /** @return the diagnostic pipeline label */
    String label();

    /** @return input control points per patch, or zero for triangle topology */
    int controlPoints();

    /** @return the declared shader binding layout; the default declares no slots */
    default ShaderResourceLayout resources() {
        return ShaderResourceLayout.EMPTY;
    }

    /**
     * Invalidates this handle for later draws. The native implementations ignore repeated
     * close calls; GL deletes the VAO and program, while Vulkan queues destruction through
     * the owning device's encoder. Call on the appropriate backend execution path.
     * This is not a GPU completion fence.
     */
    @Override
    void close();
}
