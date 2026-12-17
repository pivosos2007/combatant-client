/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Owned native compute pipeline handle. Dispatch commands borrow this handle without
 * retaining it. Keep it open until its last dispatch has been recorded, and use it only
 * with its originating device/backend. Native lifetime after close is backend-dependent.
 */
public interface RhiComputePipeline extends AutoCloseable {
    /** @return the diagnostic pipeline label, not a resource or device identity */
    String label();

    /**
     * @return the declared shader binding layout; the default declares no slots
     */
    default ShaderResourceLayout resources() {
        return ShaderResourceLayout.EMPTY;
    }

    /**
     * Releases the pipeline and invalidates it for further dispatch. The native GL and
     * Vulkan implementations ignore repeated close calls; GL deletes the program,
     * while Vulkan queues destruction through the owning device's encoder.
     * Call on the appropriate backend execution path; this is not a GPU completion fence.
     */
    @Override
    void close();
}
