/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.uniform;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MeshBuilderCapacityTest {
    /** Writes without ensureCapacity() must grow the native buffers, never write past them. */
    @Test
    void unreservedWritesGrowBuffersAndKeepData() {
        String previous = System.setProperty("combatant.render.debug", "false");
        MeshBuilder mesh;
        try {
            mesh = new MeshBuilder(DefaultVertexFormat.POSITION_COLOR, PrimitiveTopology.TRIANGLES, 1, 3);
        } finally {
            if (previous == null) System.clearProperty("combatant.render.debug");
            else System.setProperty("combatant.render.debug", previous);
        }
        try {
            mesh.beginWorld(Vec3.ZERO);
            int quads = 10_000;
            for (int q = 0; q < quads; q++) {
                int a = mesh.vec3(q, 0, 0).color(1, 2, 3, 4).next();
                int b = mesh.vec3(q, 1, 0).color(1, 2, 3, 4).next();
                int c = mesh.vec3(q, 1, 1).color(1, 2, 3, 4).next();
                int d = mesh.vec3(q, 0, 1).color(1, 2, 3, 4).next();
                mesh.quad(a, b, c, d);
            }
            mesh.end();

            assertEquals(quads * 4, mesh.getVertexCount());
            assertEquals(quads * 6, mesh.getIndicesCount());
            var vertices = mesh.vertexBufferView();
            assertEquals(quads * 4 * mesh.getVertexStride(), vertices.remaining());
            int lastVertex = (quads * 4 - 1) * mesh.getVertexStride();
            assertEquals(quads - 1, vertices.getFloat(lastVertex), 0.0f);
            var indices = mesh.indexBufferView();
            assertEquals(quads * 4 - 4, indices.getInt((quads * 6 - 1) * Integer.BYTES));
        } finally {
            mesh.close();
        }
    }

    @Test
    void putTexturedQuadMatchesAttributeWritesAndGrowsUnreserved() {
        String previous = System.setProperty("combatant.render.debug", "false");
        MeshBuilder reference;
        MeshBuilder bulk;
        try {
            reference = new MeshBuilder(combatant.client.render.engine.vertex.CombatantVertexFormats.POS2_TEXTURE_COLOR,
                    PrimitiveTopology.TRIANGLES, 4, 6);
            bulk = new MeshBuilder(combatant.client.render.engine.vertex.CombatantVertexFormats.POS2_TEXTURE_COLOR,
                    PrimitiveTopology.TRIANGLES, 1, 3);
        } finally {
            if (previous == null) System.clearProperty("combatant.render.debug");
            else System.setProperty("combatant.render.debug", previous);
        }
        try {
            reference.beginScreen();
            reference.alpha = 0.5;
            bulk.beginScreen();
            bulk.alpha = 0.5;

            for (int q = 0; q < 64; q++) {
                double x0 = q * 3.0;
                double y0 = q * 1.5;
                double x1 = x0 + 8.0;
                double y1 = y0 + 10.0;
                int r = (q * 7) & 0xFF;
                int g = (q * 13) & 0xFF;
                int b = (q * 29) & 0xFF;
                int a = 200;

                reference.ensureQuadCapacity();
                int aIdx = reference.vec2(x0, y0).raw2(0.1, 0.2).color(r, g, b, a).next();
                int bIdx = reference.vec2(x0, y1).raw2(0.1, 0.8).color(r, g, b, a).next();
                int cIdx = reference.vec2(x1, y1).raw2(0.9, 0.8).color(r, g, b, a).next();
                int dIdx = reference.vec2(x1, y0).raw2(0.9, 0.2).color(r, g, b, a).next();
                reference.quad(aIdx, bIdx, cIdx, dIdx);

                bulk.putTexturedQuad(x0, y0, x1, y1, 0.1f, 0.2f, 0.9f, 0.8f, r, g, b, a);
            }

            int tl = 0xCC112233;
            int bl = 0x80445566;
            int br = 0x40778899;
            int tr = 0xFFAABBCC;
            reference.ensureQuadCapacity();
            int aIdx = reference.vec2(1.0, 2.0).raw2(0.0, 0.0).colorArgb(tl).next();
            int bIdx = reference.vec2(1.0, 5.0).raw2(0.0, 1.0).colorArgb(bl).next();
            int cIdx = reference.vec2(7.0, 5.0).raw2(1.0, 1.0).colorArgb(br).next();
            int dIdx = reference.vec2(7.0, 2.0).raw2(1.0, 0.0).colorArgb(tr).next();
            reference.quad(aIdx, bIdx, cIdx, dIdx);
            bulk.putTexturedQuadArgb(1.0, 2.0, 7.0, 5.0, 0.0f, 0.0f, 1.0f, 1.0f, tl, bl, br, tr);

            reference.end();
            bulk.end();

            assertEquals(reference.getVertexCount(), bulk.getVertexCount());
            assertEquals(reference.getIndicesCount(), bulk.getIndicesCount());
            assertEquals(0, reference.vertexBufferView().compareTo(bulk.vertexBufferView()));
            assertEquals(0, reference.indexBufferView().compareTo(bulk.indexBufferView()));
        } finally {
            reference.close();
            bulk.close();
        }
    }
}
