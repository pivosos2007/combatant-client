/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.ViewportContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiSurfaceEffectExtentTest {
    @Test
    void acceptsOnlyMatchingSingleSampleDisplayTargets() {
        var extent = new UiSurfaceEffectExtent(1920, 1080, 960f, 540f);
        assertTrue(extent.accepts(1920, 1080, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(extent.accepts(960, 540, 1, GpuFormat.RGBA8_UNORM));
        assertFalse(extent.accepts(1920, 1080, 4, GpuFormat.RGBA8_UNORM));
        assertFalse(extent.accepts(1920, 1080, 1, GpuFormat.RGBA16_FLOAT));
        assertFalse(extent.accepts(null));
    }

    @Test
    void detachedViewportPreservesLogicalCoordinateDomainWithoutDevice() {
        var viewport = new ViewportContext(1920, 1080, 2f, 960.5f, 540.25f,
                1f, ViewportContext.ProjectionMode.CUSTOM, null);
        assertNull(viewport.projectionMatrix());
        assertEquals(new UiSurfaceEffectExtent(1920, 1080, 960.5f, 540.25f),
                UiSurfaceEffectExtent.capture(1920, 1080, viewport));
        assertEquals(new UiSurfaceEffectExtent(1920, 1080, 1920f, 1080f),
                UiSurfaceEffectExtent.capture(1920, 1080, null));
    }

    @Test
    void rejectsNonFiniteFractionalAndOverflowingPhysicalDimensions() {
        for (float invalid : new float[]{0f, -1f, 0.5f, Float.NaN, Float.POSITIVE_INFINITY, 0x1.0p31f}) {
            assertThrows(IllegalArgumentException.class, () -> UiSurfaceEffectExtent.capture(invalid, 1080, null));
            assertThrows(IllegalArgumentException.class, () -> UiSurfaceEffectExtent.capture(1920, invalid, null));
        }
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceEffectExtent(1920, 1080, Float.NaN, 540f));
        assertThrows(IllegalArgumentException.class, () -> new UiSurfaceEffectExtent(1920, 1080, 960f, Float.POSITIVE_INFINITY));
    }
}
