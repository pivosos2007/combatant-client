/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Diagnostic snapshot produced by {@link RhiStorageVolume#debugInfo()} from logical allocation
 * metadata and the observed close state. It contains no native handle and does not retain the
 * volume. The estimate is not a measurement of allocator usage or remaining GPU work.
 *
 * @param backend diagnostic backend name, not a device identity
 * @param label resource diagnostic label
 * @param width base-mip width in texels
 * @param height base-mip height in texels
 * @param depth base-mip depth in texels, not an array-layer count
 * @param mipLevels number of declared mip levels including the base level
 * @param format declared color format
 * @param usage declared allocation usage bitmask, not the current image layout
 * @param approximateBytes estimated unpadded texel payload across all mips, in bytes;
 *                         may saturate at {@link Long#MAX_VALUE}
 * @param closed observed logical close state, not completion of native destruction
 */
public record RhiVolumeDebugInfo(String backend,
                                 String label,
                                 int width,
                                 int height,
                                 int depth,
                                 int mipLevels,
                                 GpuFormat format,
                                 int usage,
                                 long approximateBytes,
                                 boolean closed) {
}
