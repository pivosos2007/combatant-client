/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;

/** Creates shared fence wrappers for resource tests without exposing a production constructor. */
public final class ReadOnlyTableFenceFixture {
    private ReadOnlyTableFenceFixture() {}

    /**
     * Wraps the supplied test fence with one initial reference owned by the caller.
     * @param gpu the fake GPU fence owned by the wrapper
     * @return a fresh reference-counted wrapper
     */
    public static Blaze3dFrameFence wrap(GpuFence gpu) {
        return new Blaze3dFrameFence(gpu);
    }
}
