/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi;

import com.mojang.renderpearl.api.GpuFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RhiColorReplayTest {
    @Test
    void matchingLayoutPreservesPixelCoordinatesAndSampleCount() {
        assertTrue(RhiColorReplay.sameLayout(1920, 1080, 1, GpuFormat.RGBA8_UNORM,
                1920, 1080, 1, GpuFormat.RGBA8_UNORM));
        assertTrue(RhiColorReplay.sameLayout(1920, 1080, 4, GpuFormat.RGBA8_UNORM,
                1920, 1080, 4, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 1, GpuFormat.RGBA8_UNORM,
                960, 1080, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 1, GpuFormat.RGBA8_UNORM,
                1920, 540, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 1, GpuFormat.RGBA8_UNORM,
                1920, 1080, 4, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 1, GpuFormat.RGBA8_UNORM,
                1920, 1080, 1, GpuFormat.RGBA16_FLOAT));
    }

    @Test
    void invalidLayoutNeverBecomesCompatible() {
        assertFalse(RhiColorReplay.sameLayout(0, 1080, 1, GpuFormat.RGBA8_UNORM,
                0, 1080, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, -1, 1, GpuFormat.RGBA8_UNORM,
                1920, -1, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 0, GpuFormat.RGBA8_UNORM,
                1920, 1080, 0, GpuFormat.RGBA8_UNORM));
        assertFalse(RhiColorReplay.sameLayout(1920, 1080, 1, null,
                1920, 1080, 1, null));
    }

    @Test
    void absentViewsAreNotLiveAliasedOrSampleable() {
        assertFalse(RhiColorReplay.isLive(null));
        assertFalse(RhiColorReplay.sharesTexture(null, null));
        assertFalse(RhiColorReplay.canSample(null, null));
        assertFalse(RhiColorReplay.compatible(null, null));
        assertNull(RhiColorReplay.distinctTarget(null, null));
    }
}
