/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw.impl;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiEllipse;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiAnalyticFieldPayloadTest {
    private static final int PARAMS = 44, STATE = 108;
    private static final int[] COLORS = {-1, -1, -1, -1};

    private static MeshBuilder mesh() {
        return new MeshBuilder(CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5, PrimitiveTopology.TRIANGLES);
    }

    private static void assertPayload(UiAnalyticFieldPayload writer, UiAnalyticFieldCoverage shape,
                                      float[] words, int mode, int count, float smoothing) {
        writer.prepare(shape);
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            writer.append(mesh, 1.0, COLORS, 0f, true);
            writer.append(mesh, 1.0, COLORS, 4f, false);
            mesh.end();
            assertEquals(8, mesh.getVertexCount());
            var data = mesh.vertexBufferView();
            int stride = mesh.getVertexStride();
            for (int i = 0; i < 8; i++) {
                int p = i * stride;
                for (int j = 0; j < 16; j++) assertEquals(words[j], data.getFloat(p + PARAMS + j * 4));
                assertEquals((float) count, data.getFloat(p + STATE));
                assertEquals(smoothing, data.getFloat(p + STATE + 4));
                assertEquals(i < 4 ? 0f : 4f, data.getFloat(p + STATE + 8));
                assertEquals(mode * 16f + (i < 4 ? 1f : 2f), data.getFloat(p + STATE + 12));
            }
            assertEquals(shape.bounds().x() - 2f, data.getFloat(0));
            assertEquals(shape.bounds().x() - 4f, data.getFloat(4 * stride));
        }
    }

    @Test void allFieldModesShareFullPayloadAndClearReusedWords() {
        var writer = new UiAnalyticFieldPayload();
        var blob = UiCompoundSdf.islandBlob(2, UiCompoundSdf.circle(10, 20, 4), UiCompoundSdf.circle(20, 20, 4),
                UiCompoundSdf.circle(30, 20, 4), UiCompoundSdf.circle(40, 20, 4));
        assertPayload(writer, blob, new float[]{6, 6, 4, 0, 16, 6, 4, 0, 26, 6, 4, 0, 36, 6, 4, 0}, 1, 4, 2);
        UiRect a = UiRect.of(10, 20, 20, 12), b = UiRect.of(25, 30, 16, 12);
        assertPayload(writer, UiCompoundSdf.smoothBoxUnion(a, 4, b, 5, 3),
                new float[]{3, 3, 20, 12, 18, 13, 16, 12, 4, 5, 0, 0, 0, 0, 0, 0}, 2, 2, 3);
        assertPayload(writer, UiCompoundSdf.smoothSquircleUnion(a, 4, b, 6, 3),
                new float[]{3, 3, 20, 12, 18, 13, 16, 12, 4, 6, 0, 0, 0, 0, 0, 0}, 3, 2, 3);
        assertPayload(writer, UiShape.circle(10, 20, 6),
                new float[]{6, 6, 6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, 1, 1, 0);
        assertPayload(writer, new UiEllipse(12, 21, 7, 4),
                new float[]{7, 4, 7, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, 5, 1, 0);
    }

    @Test void customFieldProviderNeedsNoMaterialSpecificEncoding() {
        var provider = new UiAnalyticFieldCoverage() {
            @Override public UiRect bounds() { return UiRect.of(5, 8, 10, 10); }
            @Override public void describeField(Sink sink) { sink.islandBlob(0, 1); sink.circle(10, 13, 5); }
        };
        assertPayload(new UiAnalyticFieldPayload(), provider,
                new float[]{5, 5, 5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, 1, 1, 0);
    }

    @Test void malformedDescriptionCannotEmitPreviousPreparedGeometry() {
        var writer = new UiAnalyticFieldPayload();
        writer.prepare(UiShape.circle(10, 20, 4));
        var incomplete = new UiAnalyticFieldCoverage() {
            @Override public UiRect bounds() { return UiRect.of(0, 0, 20, 20); }
            @Override public void describeField(Sink sink) { sink.islandBlob(0, 2); sink.circle(5, 5, 4); }
        };
        assertThrows(IllegalArgumentException.class, () -> writer.prepare(incomplete));
        assertThrows(IllegalStateException.class, () -> writer.circle(1, 1, 1));
        try (MeshBuilder mesh = mesh()) {
            mesh.beginLocal();
            assertThrows(IllegalStateException.class, () -> writer.append(mesh, 1.0, COLORS, 0f, true));
            mesh.end();
            assertEquals(0, mesh.getVertexCount());
        }
    }
}
