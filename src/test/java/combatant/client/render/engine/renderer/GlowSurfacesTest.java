/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GlowSurfacesTest {
    @Test
    void namesStablePresetIdsAndBlockStyleRange() {
        GlowSurfaces.Animation[] values = GlowSurfaces.Animation.values();
        for (int i = 0; i < values.length; i++) {
            assertEquals(i, values[i].shaderId(), values[i].name());
            assertFalse(values[i].id().isBlank());
        }
        assertEquals(6, GlowSurfaces.Animation.PULSE_WAVE.shaderId());
        assertEquals(7, GlowSurfaces.Animation.COSMOS.shaderId());
        assertEquals(8, GlowSurfaces.Animation.NEON_GLOW.shaderId());
        assertEquals(9, GlowSurfaces.Animation.RAINBOW_WAVE.shaderId());
        assertEquals(10, GlowSurfaces.Animation.CYBER_GRID.shaderId());
        assertEquals(11, GlowSurfaces.Animation.CLEAN.shaderId());
        assertFalse(GlowSurfaces.Animation.SWEEP.usesBlockStyle());
        assertTrue(GlowSurfaces.Animation.PULSE_WAVE.usesBlockStyle());
        assertTrue(GlowSurfaces.Animation.CLEAN.usesBlockStyle());
    }

    @Test
    void stylePayloadRoundTripsClampedWidthAndFlags() {
        assertEquals(1.2f, GlowSurfaces.packStyle(1.2f, false, false), 1e-6f);
        assertEquals(13.2f, GlowSurfaces.packStyle(1.2f, true, true), 1e-6f);
        assertEquals(0.2f, GlowSurfaces.packStyle(0.01f, false, false), 1e-6f);
        assertEquals(11.0f, GlowSurfaces.packStyle(99.0f, false, true), 1e-6f);
        assertEquals(1.2f, GlowSurfaces.packStyle(Float.NaN, false, false), 1e-6f);

        float packed = GlowSurfaces.packStyle(0.75f, true, false);
        assertEquals(0.75f, packed % 4.0f, 1e-6f);
        assertEquals(1, (int) Math.floor(packed / 4.0f + 0.0001f));
        packed = GlowSurfaces.packStyle(2.5f, false, true);
        assertEquals(2.5f, packed % 4.0f, 1e-6f);
        assertEquals(2, (int) Math.floor(packed / 4.0f + 0.0001f));
    }

    @Test
    void ribbonWidthCompensatesProjectionZoom() {
        RenderState.worldProjection.identity().m11(1.4f);
        float normal = GlowSurfaces.projectedHalfWidthWorld(10.0, 8.0);
        RenderState.worldProjection.identity().m11(5.6f);
        float zoomed = GlowSurfaces.projectedHalfWidthWorld(10.0, 8.0);
        try {
            assertTrue(normal > 0.0f);
            assertEquals(4.0f, normal / zoomed, 1.0e-4f);
        } finally {
            RenderState.worldProjection.identity();
        }
    }

    @Test
    void glowVertexFormatAddsStylePayloadWithoutChangingPreviousLayout() {
        try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS3,
                PrimitiveTopology.TRIANGLES)) {
            assertEquals(72, mesh.getVertexStride());
        }
    }
}
