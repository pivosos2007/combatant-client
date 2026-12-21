/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.framegraph.FrameGraphPhysicalResourceDescriptor;

/**
 * Narrow allocation boundary used by {@link FrameGraphPhysicalResourcePool}.
 *
 * <p>The pool owns reuse keys, scope publication and retirement; an implementation creates the
 * backend object for one descriptor and otherwise performs no planning. The implementation receives
 * the pool's retirement queue so a partially assembled allocation can be queued instead of closed
 * immediately when initialization work may have been recorded. A returned resource transfers
 * ownership to the pool; throwing must leave no untracked native object.</p>
 */
@FunctionalInterface
public interface FrameGraphPhysicalResourceAllocator {
    /**
     * Allocates one owned graph resource.
     *
     * @param allocationId physical allocation identifier from the current plan
     * @param descriptor backend-neutral physical requirements
     * @param label diagnostic allocation name
     * @param retirementQueue owner retirement queue for partial-failure cleanup
     * @return owned physical resource wrapper, never {@code null}
     */
    FrameGraphPhysicalResource allocate(int allocationId,
                                        FrameGraphPhysicalResourceDescriptor descriptor,
                                        String label,
                                        FrameResourceRetirementQueue retirementQueue);
}
