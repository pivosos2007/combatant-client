/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.jetbrains.annotations.Nullable;

/**
 * Result of one post-process pass. A non-null region is a clipped local scissor the graph may
 * composite directly into the scene target; null means the pass wrote the complete destination.
 */
public record PostProcessRenderResult(boolean applied, @Nullable NativeDrawScissor region) {
    public static final PostProcessRenderResult NONE = new PostProcessRenderResult(false, null);
    public static final PostProcessRenderResult FULL = new PostProcessRenderResult(true, null);

    public static PostProcessRenderResult region(@Nullable NativeDrawScissor region) {
        if (region == null || region.empty()) return NONE;
        return new PostProcessRenderResult(true, region);
    }
}
