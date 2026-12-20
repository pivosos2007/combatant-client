/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class TargetCrystalGeometryTest {
    private static final int[] COUNTS = {1, 9, 14};

    @Test
    void layoutPreservesOrbitSizeCountAndTargetIdentity() {
        for (int count : new int[]{1, 9, 14}) {
            var placements = TargetCrystalGeometry.layout(count, 1.0f, 0.6f, 1.8f);
            assertEquals(count, placements.size());
            for (int i = 0; i < placements.size(); i++) {
                var p = placements.get(i);
                assertTrue(Double.isFinite(p.position().x));
                assertTrue(Double.isFinite(p.position().y));
                assertTrue(Double.isFinite(p.position().z));
                assertTrue(p.position().y >= 0.2 + 1.8 * 0.12 - 1e-9);
                assertTrue(p.position().y <= 0.2 + 1.8 * 0.76 + 1e-9);
                assertTrue(p.sizeScale() >= 1.18f && p.sizeScale() <= 1.52f);
                assertEquals(i / (float) count, p.phase(), 1e-6f);
            }
        }
        assertTrue(TargetCrystalGeometry.layout(0, 1.0f, 0.6f, 1.8f).isEmpty());

        var narrow = TargetCrystalGeometry.layout(9, 1.0f, 0.6f, 1.8f);
        var wide = TargetCrystalGeometry.layout(9, 1.0f, 1.2f, 1.8f);
        double narrowRadius = Math.hypot(narrow.getFirst().position().x, narrow.getFirst().position().z);
        double wideRadius = Math.hypot(wide.getFirst().position().x, wide.getFirst().position().z);
        assertTrue(wideRadius > narrowRadius);
        var tall = TargetCrystalGeometry.layout(9, 1.0f, 0.6f, 2.4f);
        assertTrue(tall.get(4).position().y > narrow.get(4).position().y);

        Object firstTarget = new Object();
        Object secondTarget = new Object();
        assertFalse(TargetCrystalGeometry.layoutChanged(firstTarget, firstTarget, 9, 9, 1.0f, 1.00005f));
        assertTrue(TargetCrystalGeometry.layoutChanged(firstTarget, secondTarget, 9, 9, 1.0f, 1.0f));
        assertTrue(TargetCrystalGeometry.layoutChanged(firstTarget, firstTarget, 9, 14, 1.0f, 1.0f));
        assertTrue(TargetCrystalGeometry.layoutChanged(firstTarget, firstTarget, 9, 9, 1.0f, 1.25f));
        assertTrue(TargetCrystalGeometry.layoutChanged(firstTarget, firstTarget, 9, 9, Float.NaN, 1.0f));
    }

    @Test
    void facetedDefaultUsesNonzeroBaselineAndFinishDifferencesRemainExplicit() {
        assertEquals(0.0f, TargetCrystalGeometry.Finish.FACETED.id);
        assertEquals(1.0f, TargetCrystalGeometry.Finish.FRESNEL.id);
        assertEquals(2.0f, TargetCrystalGeometry.Finish.EMISSIVE.id);
        assertEquals(1.0f, TargetCrystalGeometry.Finish.FACETED.resolveIntensity(0.0f));
        assertEquals(1.0f, TargetCrystalGeometry.Finish.FACETED.resolveIntensity(0.85f));
        assertEquals(0.85f, TargetCrystalGeometry.Finish.FRESNEL.resolveIntensity(0.85f));
        assertEquals(0.85f, TargetCrystalGeometry.Finish.EMISSIVE.resolveIntensity(0.85f));
        assertEquals(2.0f, TargetCrystalGeometry.Finish.EMISSIVE.resolveIntensity(4.0f));
        assertEquals(0.0f, TargetCrystalGeometry.Finish.FRESNEL.resolveIntensity(Float.NaN));
    }

    @Test
    void materialGeometryHasOutwardUnitFacetNormalsAndExpectedByteCosts() {
        for (int count : COUNTS) {
            var instances = instances(count, 0.6f, 1.8f);
            try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS2,
                    PrimitiveTopology.TRIANGLES)) {
                mesh.beginWorld(Vec3.ZERO);
                mesh.ensureCapacity(count * TargetCrystalGeometry.VERTICES_PER_CRYSTAL,
                        count * TargetCrystalGeometry.INDICES_PER_CRYSTAL);
                for (int i = 0; i < instances.size(); i++) {
                    TargetCrystalGeometry.appendMaterialGeometry(mesh, Vec3.ZERO, instances.get(i), 0.0f,
                            0xFF44AAEE, 1.25f, i, 0.35f, 1.0f,
                            TargetCrystalGeometry.Finish.FACETED,
                            TargetCrystalGeometry.Finish.FACETED.resolveIntensity(0.0f));
                }
                mesh.end();

                assertEquals(count * TargetCrystalGeometry.VERTICES_PER_CRYSTAL, mesh.getVertexCount());
                assertEquals(count * TargetCrystalGeometry.INDICES_PER_CRYSTAL, mesh.getIndicesCount());
                int stride = mesh.getVertexStride();
                assertEquals(56, stride, "POS3_TEXTURE_COLOR_PARAMS2 vertex stride");
                ByteBuffer vertices = mesh.vertexBufferView();
                ByteBuffer indices = mesh.indexBufferView();
                var first = instances.getFirst();
                Vec3 center = first.worldCenter(Vec3.ZERO, 0.0f);
                for (int tri = 0; tri < TargetCrystalGeometry.TRIANGLES_PER_CRYSTAL; tri++) {
                    int i0 = indices.getInt(tri * 12);
                    int i1 = indices.getInt(tri * 12 + 4);
                    int i2 = indices.getInt(tri * 12 + 8);
                    assertEquals(i0 + 1, i1);
                    assertEquals(i0 + 2, i2);
                    int v0 = i0 * stride;
                    int v1 = i1 * stride;
                    int v2 = i2 * stride;
                    assertEquals(1.25f, vertices.getFloat(v0 + 24));
                    assertEquals(0.0f, vertices.getFloat(v0 + 28));
                    assertEquals(0.35f, vertices.getFloat(v0 + 32));
                    assertEquals(1.0f, vertices.getFloat(v0 + 36), 1e-6f,
                            "FACETED receives its nonzero baseline instead of zero");
                    float nx = vertices.getFloat(v0 + 40);
                    float ny = vertices.getFloat(v0 + 44);
                    float nz = vertices.getFloat(v0 + 48);
                    assertEquals(1.0f, nx * nx + ny * ny + nz * nz, 1e-4f);
                    assertEquals(nx, vertices.getFloat(v1 + 40), 1e-6f);
                    assertEquals(ny, vertices.getFloat(v2 + 44), 1e-6f);
                    assertEquals(nz, vertices.getFloat(v2 + 48), 1e-6f);

                    float ax = vertices.getFloat(v0), ay = vertices.getFloat(v0 + 4), az = vertices.getFloat(v0 + 8);
                    float bx = vertices.getFloat(v1), by = vertices.getFloat(v1 + 4), bz = vertices.getFloat(v1 + 8);
                    float cx = vertices.getFloat(v2), cy = vertices.getFloat(v2 + 4), cz = vertices.getFloat(v2 + 8);
                    float mx = (ax + bx + cx) / 3f - (float) center.x;
                    float my = (ay + by + cy) / 3f - (float) center.y;
                    float mz = (az + bz + cz) / 3f - (float) center.z;
                    assertTrue(nx * mx + ny * my + nz * mz > 0.0f,
                            "facet normal must point away from the crystal center");
                    float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
                    float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
                    float wx = e1y * e2z - e1z * e2y;
                    float wy = e1z * e2x - e1x * e2z;
                    float wz = e1x * e2y - e1y * e2x;
                    assertTrue(wx * nx + wy * ny + wz * nz > 0.0f,
                            "triangle winding must agree with the outward normal");
                    assertEquals((byte) 0x44, vertices.get(v0 + 20));
                    assertEquals((byte) 0xAA, vertices.get(v0 + 21));
                    assertEquals((byte) 0xEE, vertices.get(v0 + 22));
                    assertEquals((byte) 0xFF, vertices.get(v0 + 23));
                }
            }
        }
    }

    @Test
    void finishIdAndHitTravelInExistingVertexAttributes() {
        var instance = instances(1, 0.6f, 1.8f).getFirst();
        for (var finish : TargetCrystalGeometry.Finish.values()) {
            float resolved = finish.resolveIntensity(0.85f);
            try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS2,
                    PrimitiveTopology.TRIANGLES)) {
                mesh.beginWorld(Vec3.ZERO);
                TargetCrystalGeometry.appendMaterialGeometry(mesh, Vec3.ZERO, instance, 0.0f,
                        0xFF112233, 2.0f, 0, 0.6f, 1.0f, finish, resolved);
                mesh.end();
                var vertices = mesh.vertexBufferView();
                assertEquals(finish.id, vertices.getFloat(28));
                assertEquals(0.6f, vertices.getFloat(32));
                assertEquals(resolved, vertices.getFloat(36));
                assertTrue(vertices.getFloat(36) > 0.0f, "every finish passes a positive intensity");
            }
        }
    }

    @Test
    void haloBillboardsEmitQuadPerCrystalInsideBoundedExtent() {
        for (int count : COUNTS) {
            var instances = instances(count, 0.6f, 1.8f);
            try (MeshBuilder halo = new MeshBuilder(DefaultVertexFormat.POSITION_TEX_COLOR,
                    PrimitiveTopology.TRIANGLES)) {
                halo.beginWorld(Vec3.ZERO);
                halo.ensureCapacity(count * TargetCrystalGeometry.HALO_VERTICES_PER_CRYSTAL,
                        count * TargetCrystalGeometry.HALO_INDICES_PER_CRYSTAL);
                for (var crystal : instances) {
                    TargetCrystalGeometry.appendHaloBillboard(
                            halo,
                            crystal.worldCenter(Vec3.ZERO, 0.0f),
                            crystal.haloHalfExtent(1.0f, 0.5f),
                            new Vector3f(1.0f, 0.0f, 0.0f),
                            new Vector3f(0.0f, 1.0f, 0.0f),
                            0x40AABBCC);
                }
                halo.end();
                assertEquals(count * 4, halo.getVertexCount());
                assertEquals(count * 6, halo.getIndicesCount());
                int stride = halo.getVertexStride();
                assertEquals(24, stride, "POSITION_TEX_COLOR vertex stride");
                ByteBuffer vertices = halo.vertexBufferView();
                ByteBuffer indices = halo.indexBufferView();
                var first = instances.getFirst();
                var center = first.worldCenter(Vec3.ZERO, 0.0f);
                float extent = first.haloHalfExtent(1.0f, 0.5f);
                assertTrue(extent > TargetCrystalGeometry.BASE_SIZE);
                for (int v = 0; v < 4; v++) {
                    int off = v * stride;
                    float x = vertices.getFloat(off);
                    float y = vertices.getFloat(off + 4);
                    float z = vertices.getFloat(off + 8);
                    assertTrue(Math.abs(x - center.x) <= extent + 1e-4);
                    assertTrue(Math.abs(y - center.y) <= extent + 1e-4);
                    assertTrue(Math.abs(z - center.z) <= extent + 1e-4);
                    assertTrue(Math.abs(x - center.x) >= extent - 1e-4);
                    assertTrue(Math.abs(y - center.y) >= extent - 1e-4);
                    assertTrue(Math.abs(z - center.z) <= 1e-5);
                    assertEquals(0x40, vertices.get(off + 23) & 0xFF);
                    float u = vertices.getFloat(off + 12);
                    float w = vertices.getFloat(off + 16);
                    assertTrue(u == 0.0f || u == 1.0f);
                    assertTrue(w == 0.0f || w == 1.0f);
                }
                assertEquals(0, indices.getInt(0));
                assertEquals(1, indices.getInt(4));
                assertEquals(2, indices.getInt(8));
                assertEquals(2, indices.getInt(12));
                assertEquals(3, indices.getInt(16));
                assertEquals(0, indices.getInt(20));
            }
        }
    }

    private static List<TargetCrystalGeometry.Instance> instances(int count, float width, float height) {
        return TargetCrystalGeometry.layout(count, 1.0f, width, height).stream()
                .map(p -> new TargetCrystalGeometry.Instance(p.position(), p.rotation(), p.sizeScale(), p.phase()))
                .toList();
    }
}
