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

final class UiSurfaceEffectEncoderHaloTest {
    private static final int COLOR_OFFSET = 24;

    private static DrawBatch record(int color) {
        var owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            owner.drawContext().surfaceEffect().haloGlow(10, 20, 100, 40, 8,
                    1, 0.25f, 0.0f, true, 0.0f, false, color, UiEffectPalette.solid(color));
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.HALO_GLOW, null, null);
            assertNotNull(batch);
            assertEquals(4, batch.mesh.getVertexCount());
            return batch;
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }

    @Test
    void haloGlowVerticesCarryAuthoredColorAlpha() {
        DrawBatch batch = record(0x80FF8000);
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
    void zeroAlphaHaloVerticesAreNotForcedOpaque() {
        DrawBatch batch = record(0x00FFFFFF);
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        for (int vertex = 0; vertex < 4; vertex++) {
            assertEquals(0, data.get(vertex * stride + COLOR_OFFSET + 3) & 255,
                    "alpha at vertex " + vertex);
        }
    }
}
