/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.shockwave;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class ShockwaveTargetCacheTest {
    @Test
    void descriptorsReuseByExtentFormatAndTargetSlot() {
        var cache = new ShockwaveTargetCache("owner", "first", "second");
        var first = cache.descriptor(false, 360, 240, GpuFormat.RGBA8_UNORM);
        var second = cache.descriptor(true, 360, 240, GpuFormat.RGBA8_UNORM);

        assertSame(first, cache.descriptor(false, 360, 240, GpuFormat.RGBA8_UNORM));
        assertSame(second, cache.descriptor(true, 360, 240, GpuFormat.RGBA8_UNORM));
        assertNotSame(first, second);
        assertEquals("first", first.logicalName());
        assertEquals("second", second.logicalName());
        assertEquals("owner", first.owner());
        assertEquals("owner", second.owner());
        assertEquals(TransientTargetDescriptor.Lifetime.FRAME, first.lifetime());
        assertFalse(first.depth());
        assertEquals(360, first.width());
        assertEquals(240, first.height());
        assertEquals(GpuFormat.RGBA8_UNORM, first.colorFormat());

        var resized = cache.descriptor(false, 640, 240, GpuFormat.RGBA8_UNORM);
        assertNotSame(first, resized);
        assertEquals(640, resized.width());
        assertEquals(360, first.width());
        var hdr = cache.descriptor(true, 640, 240, GpuFormat.RGBA16_FLOAT);
        assertNotSame(second, hdr);
        assertEquals(GpuFormat.RGBA16_FLOAT, hdr.colorFormat());
        assertEquals(GpuFormat.RGBA8_UNORM, resized.colorFormat());
        assertSame(hdr, cache.descriptor(true, 640, 240, GpuFormat.RGBA16_FLOAT));
    }
}
