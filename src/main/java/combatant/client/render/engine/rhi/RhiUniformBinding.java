/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Named uniform-buffer slice bound by an ordinary or fullscreen render command. The binding borrows
 * the slice and its backing buffer without retaining them or recording a submission. Command
 * construction checks only that the name is declared by pipeline metadata when the pipeline domain
 * is known; backend submission validates byte range, alignment, pipeline layout compatibility and
 * device lifetime at its own boundary. Duplicate names are not rejected by the record; backend pass
 * binding applies declarations in list order, so the last declaration wins.
 *
 * @param name uniform block name declared by the pipeline metadata; null bindings are ignored by builders
 * @param slice borrowed byte range of the backing GPU buffer
 */
public record RhiUniformBinding(String name, GpuBufferSlice slice) {
}
