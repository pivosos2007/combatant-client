/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

/**
 * Optional contract for post-process passes that can render a conservative local scissor
 * instead of the complete destination. {@code allowLocalRegion} is false for multi-pass
 * chains, where writing only a region would leave stale pixels for later passes to sample.
 */
public interface PostProcessRegionedPass extends PostProcessPass {
    PostProcessRenderResult renderRegioned(PostProcessExecutionContext execution, boolean allowLocalRegion);

    @Override
    default boolean render(PostProcessExecutionContext execution) {
        return renderRegioned(execution, false).applied();
    }
}
