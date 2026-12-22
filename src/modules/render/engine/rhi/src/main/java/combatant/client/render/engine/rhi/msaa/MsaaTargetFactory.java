/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.msaa;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Creates one concrete multisampled target for the frame pool.
 * Implementations may allocate device resources, so creation belongs on the owning render path
 * and may throw when the active backend cannot construct matching attachments.
 *
 * @param <T> concrete target type owned by the pool
 */
@FunctionalInterface
public interface MsaaTargetFactory<T extends MsaaTarget> {
    /**
     * Creates one allocated target.
     *
     * @param name diagnostic allocation label
     * @param width width in pixels
     * @param height height in pixels
     * @param depth whether a matching depth attachment is required
     * @param samples requested sample count greater than one
     * @param format requested color attachment format
     * @return allocated target whose actual sample count is reported by {@link MsaaTarget#getSamples()}
     */
    T create(String name, int width, int height, boolean depth, int samples, GpuFormat format);
}
