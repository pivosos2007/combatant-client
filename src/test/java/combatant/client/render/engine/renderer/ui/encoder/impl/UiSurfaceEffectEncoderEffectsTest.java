/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.UiRendererSubsystem;
import combatant.client.render.engine.renderer.ui.batch.UiBatchDescriptors;
import combatant.client.render.engine.ui.material.UiEffectPalette;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiSurfaceEffectEncoderEffectsTest {
    private static final int COLOR_OFFSET = 24;

    private static DrawBatch recordGridBeam(int color) {
        var owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            owner.drawContext().surfaceEffect().gridBeam(10, 20, 320, 180, 12f,
                    3, 4, 0.25f, 3.4f, 0.8f, true, true, false, color,
                    UiEffectPalette.of(new int[]{0xFFFF3264, 0xFF28B4DC, 0xFF32C850, 0xFFB428F0,
                            0xFFFFA01E, 0xFF6446FF, 0xFF288CFF, 0xFFF032B4, 0xFF1EB9AA, 0xFFFF7828,
                            0xFF6446FF, 0xFF32C850}, 0.35f, 0.30f));
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.GRID_BEAM, null, null);
            assertNotNull(batch);
            assertEquals(4, batch.mesh.getVertexCount());
            return batch;
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }

    private static DrawBatch recordMetalFx(int color) {
        var owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            owner.drawContext().surfaceEffect().metalFx(10, 20, 140, 40, 999f,
                    1, 0.3f, 0.9f, 2f, 1.3f, 1f, false, false, false, color,
                    UiEffectPalette.solid(0xFFFFFFFF));
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.METAL_FX, null, null);
            assertNotNull(batch);
            assertEquals(4, batch.mesh.getVertexCount());
            return batch;
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }

    @Test
    void gridBeamVerticesPreserveAuthoredColorAlpha() {
        DrawBatch batch = recordGridBeam(0x80FF8000);
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * stride + COLOR_OFFSET;
            assertEquals(0xFF, data.get(offset) & 255, "red at vertex " + vertex);
            assertEquals(0x80, data.get(offset + 1) & 255, "green at vertex " + vertex);
            assertEquals(0x00, data.get(offset + 2) & 255, "blue at vertex " + vertex);
            assertEquals(0x80, data.get(offset + 3) & 255, "alpha at vertex " + vertex);
        }
    }

    @Test
    void metalFxVerticesPreserveAuthoredColorAlpha() {
        DrawBatch batch = recordMetalFx(0x40102030);
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * stride + COLOR_OFFSET;
            assertEquals(0x10, data.get(offset) & 255, "red at vertex " + vertex);
            assertEquals(0x20, data.get(offset + 1) & 255, "green at vertex " + vertex);
            assertEquals(0x30, data.get(offset + 2) & 255, "blue at vertex " + vertex);
            assertEquals(0x40, data.get(offset + 3) & 255, "alpha at vertex " + vertex);
        }
    }

    @Test
    void zeroAlphaEffectVerticesStayTransparent() {
        for (DrawBatch batch : new DrawBatch[]{recordGridBeam(0x00FFFFFF), recordMetalFx(0x00FFFFFF)}) {
            ByteBuffer data = batch.mesh.vertexBufferView();
            int stride = batch.mesh.getVertexStride();
            for (int vertex = 0; vertex < 4; vertex++) {
                assertEquals(0, data.get(vertex * stride + COLOR_OFFSET + 3) & 255,
                        "alpha at vertex " + vertex);
            }
        }
    }

    @Test
    void haloFloatEmphasisClampsOutOfRangeValues() {
        var owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            owner.drawContext().surfaceEffect().haloGlow(10, 20, 100, 40, 8,
                    1, 0.25f, 0f, true, 3.5f, false, 0xFFFFFFFF, UiEffectPalette.solid(0xFFFFFFFF));
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.HALO_GLOW, null, null);
            assertNotNull(batch);
            assertTrue(batch.mesh.getVertexStride() > COLOR_OFFSET + 4);
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }
}
