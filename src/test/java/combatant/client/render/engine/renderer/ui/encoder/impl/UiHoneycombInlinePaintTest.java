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
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientStops;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

final class UiHoneycombInlinePaintTest {
    private static final int COLOR_OFFSET = 24;
    private static final int PARAMS7_OFFSET = 140;

    private static DrawBatch record(UiPaint paint) {
        var owner = new UiRendererSubsystem();
        owner.batcher().begin();
        try {
            owner.drawContext().material().materialPrimitive(
                    UiShape.roundedRect(10, 20, 100, 40, 8), paint, UiHoneycombMaterialSpec.HEX_PATH);
            DrawBatch batch = owner.batcher().getOrCreate(UiBatchDescriptors.HONEYCOMB, null, null);
            assertNotNull(batch);
            assertEquals(4, batch.mesh.getVertexCount());
            assertEquals(6, batch.mesh.getIndicesCount());
            return batch;
        } finally {
            owner.batcher().releaseAfterDeferred();
        }
    }

    private static void assertVertexColor(ByteBuffer data, int stride, int vertex, int argb) {
        int offset = vertex * stride + COLOR_OFFSET;
        assertEquals((argb >>> 16) & 255, data.get(offset) & 255, "red at vertex " + vertex);
        assertEquals((argb >>> 8) & 255, data.get(offset + 1) & 255, "green at vertex " + vertex);
        assertEquals(argb & 255, data.get(offset + 2) & 255, "blue at vertex " + vertex);
        assertEquals((argb >>> 24) & 255, data.get(offset + 3) & 255, "alpha at vertex " + vertex);
    }

    private static void assertColdColor(ByteBuffer data, int stride, int vertex, int argb) {
        int offset = vertex * stride + PARAMS7_OFFSET;
        assertEquals(((argb >>> 16) & 255) / 255f, data.getFloat(offset), 1e-6f);
        assertEquals(((argb >>> 8) & 255) / 255f, data.getFloat(offset + 4), 1e-6f);
        assertEquals((argb & 255) / 255f, data.getFloat(offset + 8), 1e-6f);
    }

    @Test void cornerGradientUsesAllFourAuthoredCornersInQuadOrder() {
        int topLeft = 0xFFFF0000, topRight = 0xFF00FF00, bottomRight = 0xFF0000FF, bottomLeft = 0xFFFFFF00;
        DrawBatch batch = record(UiPaint.corners(topLeft, topRight, bottomRight, bottomLeft));
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        // Quad vertices are emitted top-left, bottom-left, bottom-right, top-right.
        assertVertexColor(data, stride, 0, topLeft);
        assertVertexColor(data, stride, 1, bottomLeft);
        assertVertexColor(data, stride, 2, bottomRight);
        assertVertexColor(data, stride, 3, topRight);
        assertColdColor(data, stride, 0, topLeft);
        assertColdColor(data, stride, 1, bottomLeft);
        assertColdColor(data, stride, 2, bottomRight);
        assertColdColor(data, stride, 3, topRight);
    }

    @Test void inlineLinearGradientInterpolatesCornersInsteadOfFirstColorFallback() {
        int start = 0xFF102030, end = 0xFFA0B0C0;
        DrawBatch batch = record(UiPaint.linear(start, end, 0f, 0f));
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        assertVertexColor(data, stride, 0, start);
        assertVertexColor(data, stride, 1, start);
        assertVertexColor(data, stride, 2, end);
        assertVertexColor(data, stride, 3, end);
        assertColdColor(data, stride, 0, start);
        assertColdColor(data, stride, 3, end);
    }

    @Test void solidPaintStillProducesOneUniformHoneycombQuad() {
        DrawBatch batch = record(UiPaint.solid(0xFF123456));
        ByteBuffer data = batch.mesh.vertexBufferView();
        int stride = batch.mesh.getVertexStride();
        for (int vertex = 0; vertex < 4; vertex++) {
            assertVertexColor(data, stride, vertex, 0xFF123456);
            assertColdColor(data, stride, vertex, 0xFF123456);
        }
    }

    @Test void variableGradientStaysExplicitlyRejectedRatherThanReducedToSolidColor() {
        var shape = UiShape.roundedRect(10, 20, 100, 40, 8);
        var paint = UiPaint.gradient(new UiGradient(new UiGradient.Linear(0f, 0f),
                UiGradientStops.of(new float[]{0f, .5f, 1f},
                        new int[]{0xFFFF0000, 0xFF00FF00, 0xFF0000FF},
                        UiGradientStops.Spread.PAD, UiGradientStops.Interpolation.STRAIGHT_SRGB)));
        String reason = UiMaterialEncoder.rejection(shape, paint, UiHoneycombMaterialSpec.HEX_PATH);
        assertNotNull(reason);
        assertTrue(reason.contains("variable"), reason);
        assertNotNull(UiMaterialEncoder.rejection(shape,
                UiPaint.linear(0xFFFFFFFF, 0xFF000000, Float.NaN, 0f), UiHoneycombMaterialSpec.HEX_PATH));
        assertNotNull(UiMaterialEncoder.rejection(shape,
                UiPaint.linear(0xFFFFFFFF, 0xFF000000, 0f, Float.POSITIVE_INFINITY),
                UiHoneycombMaterialSpec.HEX_PATH));
    }
}
