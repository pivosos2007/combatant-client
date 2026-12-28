/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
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
    void exactlyTwoModesAndLegacyFacetedLoadsAsFresnelWithoutTouchingOtherFields() {
        assertEquals(2, TargetCrystalGeometry.Finish.values().length);
        assertEquals(TargetCrystalGeometry.Finish.FRESNEL, TargetCrystalGeometry.Finish.values()[0]);
        assertEquals(TargetCrystalGeometry.Finish.EMISSIVE, TargetCrystalGeometry.Finish.values()[1]);
        assertEquals(0.0f, TargetCrystalGeometry.Finish.FRESNEL.id);
        assertEquals(1.0f, TargetCrystalGeometry.Finish.EMISSIVE.id);
        assertEquals(0.0f, TargetCrystalGeometry.Finish.FRESNEL.resolveIntensity(0.0f));
        assertEquals(0.85f, TargetCrystalGeometry.Finish.FRESNEL.resolveIntensity(0.85f));
        assertEquals(1.15f, TargetCrystalGeometry.Finish.EMISSIVE.resolveIntensity(1.15f));
        assertEquals(2.0f, TargetCrystalGeometry.Finish.EMISSIVE.resolveIntensity(4.0f));
        assertEquals(0.0f, TargetCrystalGeometry.Finish.FRESNEL.resolveIntensity(Float.NaN));

        var finish = new EnumValue<>("targetEspCrystalFinish",
                TargetCrystalGeometry.Finish.FRESNEL, TargetCrystalGeometry.Finish.values());
        var intensity = new NumberValue<Float>("targetEspCrystalFinishIntensity", 1.0f, 0.0f, 2.0f);
        assertEquals(List.of("fresnel", "emissive"), finish.getOptions());
        assertEquals(LoadResult.Status.APPLIED, finish.fromJson("emissive").status());
        assertEquals(LoadResult.Status.APPLIED, intensity.fromJson(0.35).status());
        assertEquals(TargetCrystalGeometry.Finish.EMISSIVE, finish.get());
        assertEquals(0.35f, intensity.get(), 1e-6f);

        LoadResult legacy = finish.fromJson("FACETED");
        assertEquals(LoadResult.Status.APPLIED, legacy.status());
        assertEquals(TargetCrystalGeometry.Finish.FRESNEL, finish.get());
        assertEquals("fresnel", finish.toJson());
        assertEquals(0.35f, intensity.get(), 1e-6f, "legacy finish fallback must not reset other fields");

        LoadResult invalid = finish.fromJson("BOGUS");
        assertEquals(LoadResult.Status.INVALID, invalid.status());
        assertEquals(TargetCrystalGeometry.Finish.FRESNEL, finish.get());
        assertEquals(0.35f, intensity.get(), 1e-6f);
    }

    @Test
    void materialGeometryHasRealFacetUvsOutwardNormalsAndCleanCosts() {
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
                            TargetCrystalGeometry.Finish.FRESNEL, 0.75f);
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
                int sideTriangles = 0;
                int capTriangles = 0;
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
                    assertEquals(0.75f, vertices.getFloat(v0 + 36), 1e-6f);
                    float kind = (float) Math.floor(vertices.getFloat(v0 + 52));
                    if (kind < 0.5f) sideTriangles++;
                    else capTriangles++;
                    assertTrue(kind == TargetCrystalGeometry.FACE_KIND_SIDE
                            || kind == TargetCrystalGeometry.FACE_KIND_CAP);
                    float phase = vertices.getFloat(v0 + 52) - kind;
                    assertTrue(phase >= 0.0f && phase < 1.0f);

                    float nx = vertices.getFloat(v0 + 40);
                    float ny = vertices.getFloat(v0 + 44);
                    float nz = vertices.getFloat(v0 + 48);
                    assertEquals(1.0f, nx * nx + ny * ny + nz * nz, 1e-4f);
                    assertEquals(nx, vertices.getFloat(v1 + 40), 1e-6f);
                    assertEquals(ny, vertices.getFloat(v1 + 44), 1e-6f);
                    assertEquals(nz, vertices.getFloat(v1 + 48), 1e-6f);
                    assertEquals(nx, vertices.getFloat(v2 + 40), 1e-6f);
                    assertEquals(ny, vertices.getFloat(v2 + 44), 1e-6f);
                    assertEquals(nz, vertices.getFloat(v2 + 48), 1e-6f);

                    float ax = vertices.getFloat(v0), ay = vertices.getFloat(v0 + 4), az = vertices.getFloat(v0 + 8);
                    float bx = vertices.getFloat(v1), by = vertices.getFloat(v1 + 4), bz = vertices.getFloat(v1 + 8);
                    float cx = vertices.getFloat(v2), cy = vertices.getFloat(v2 + 4), cz = vertices.getFloat(v2 + 8);
                    float mx = (ax + bx + cx) / 3f - (float) center.x;
                    float my = (ay + by + cy) / 3f - (float) center.y;
                    float mz = (az + bz + cz) / 3f - (float) center.z;
                    assertTrue(nx * mx + ny * my + nz * mz > 0.0f);
                    float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
                    float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
                    float wx = e1y * e2z - e1z * e2y;
                    float wy = e1z * e2x - e1x * e2z;
                    float wz = e1x * e2y - e1y * e2x;
                    assertTrue(wx * nx + wy * ny + wz * nz > 0.0f);

                    float u0 = vertices.getFloat(v0 + 12), w0 = vertices.getFloat(v0 + 16);
                    float u1 = vertices.getFloat(v1 + 12), w1 = vertices.getFloat(v1 + 16);
                    float u2 = vertices.getFloat(v2 + 12), w2 = vertices.getFloat(v2 + 16);
                    if (kind == TargetCrystalGeometry.FACE_KIND_SIDE) {
                        assertTrue(isCorner(u0, w0) && isCorner(u1, w1) && isCorner(u2, w2),
                                "side quads must use real quad corners, not a fake triangle diagonal");
                    } else {
                        assertTrue(validCapBarycentric(u0, w0) && validCapBarycentric(u1, w1)
                                && validCapBarycentric(u2, w2));
                    }
                    assertEquals((byte) 0x44, vertices.get(v0 + 20));
                    assertEquals((byte) 0xAA, vertices.get(v0 + 21));
                    assertEquals((byte) 0xEE, vertices.get(v0 + 22));
                    assertEquals((byte) 0xFF, vertices.get(v0 + 23));
                }
                assertEquals(16, sideTriangles);
                assertEquals(16, capTriangles);
            }
        }
    }

    @Test
    void edgeRibbonsCoverEveryRealEdgeAcrossAnglesWithoutDegenerateQuads() {
        var crystal = instances(1, 0.6f, 1.8f).getFirst();
        Vec3[] cameras = {
                new Vec3(0.0, 1.2, -4.0),
                new Vec3(3.5, 2.4, -2.0),
                new Vec3(-2.5, 0.4, 3.5)
        };
        float[] times = {0.0f, 0.8f, 2.4f, 5.7f};
        float[] orbits = {0.0f, 0.9f, 2.3f, 4.4f};
        for (Vec3 cameraPos : cameras) {
            for (float time : times) {
                for (float orbit : orbits) {
                    try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS2,
                            PrimitiveTopology.TRIANGLES)) {
                        mesh.beginWorld(Vec3.ZERO);
                        TargetCrystalGeometry.appendEdgeRibbons(mesh, Vec3.ZERO, crystal, orbit, time,
                                1.0f, cameraPos, 0xFF44AAEE, 0.4f,
                                TargetCrystalGeometry.Finish.FRESNEL, 0.9f);
                        mesh.end();
                        assertEquals(TargetCrystalGeometry.EDGE_VERTICES_PER_CRYSTAL, mesh.getVertexCount());
                        assertEquals(TargetCrystalGeometry.EDGE_INDICES_PER_CRYSTAL, mesh.getIndicesCount());
                        int stride = mesh.getVertexStride();
                        ByteBuffer vertices = mesh.vertexBufferView();
                        ByteBuffer indices = mesh.indexBufferView();
                        for (int quad = 0; quad < TargetCrystalGeometry.EDGES_PER_CRYSTAL; quad++) {
                            int base = quad * 4;
                            assertEquals(base, indices.getInt(quad * 24));
                            assertEquals(base + 1, indices.getInt(quad * 24 + 4));
                            assertEquals(base + 2, indices.getInt(quad * 24 + 8));
                            assertEquals(base + 2, indices.getInt(quad * 24 + 12));
                            assertEquals(base + 3, indices.getInt(quad * 24 + 16));
                            assertEquals(base, indices.getInt(quad * 24 + 20));
                            Vector3f[] p = new Vector3f[4];
                            for (int k = 0; k < 4; k++) {
                                int off = (base + k) * stride;
                                p[k] = new Vector3f(vertices.getFloat(off), vertices.getFloat(off + 4),
                                        vertices.getFloat(off + 8));
                                assertTrue(Float.isFinite(p[k].x) && Float.isFinite(p[k].y) && Float.isFinite(p[k].z));
                                float nx = vertices.getFloat(off + 40);
                                float ny = vertices.getFloat(off + 44);
                                float nz = vertices.getFloat(off + 48);
                                assertEquals(1.0f, nx * nx + ny * ny + nz * nz, 1e-4f);
                                assertEquals(0.9f, vertices.getFloat(off + 36), 1e-6f);
                                assertEquals(0.0f, vertices.getFloat(off + 28));
                                assertEquals(0.4f, vertices.getFloat(off + 32), 1e-6f);
                                float expectedU = k < 2 ? 0.0f : 1.0f;
                                float expectedV = k == 0 || k == 3 ? 0.0f : 1.0f;
                                assertEquals(expectedU, vertices.getFloat(off + 12));
                                assertEquals(expectedV, vertices.getFloat(off + 16));
                            }
                            Vector3f tangent = new Vector3f(p[3]).sub(p[0]);
                            Vector3f width = new Vector3f(p[1]).sub(p[0]);
                            assertTrue(tangent.length() > 1e-6f);
                            assertTrue(width.length() > 1e-6f);
                            assertTrue(new Vector3f(tangent).cross(width).length() > 1e-8f);
                        }
                    }
                }
            }
        }
        assertTrue(TargetCrystalGeometry.edgeHalfWidth(0.2f, 5.0f) > 0.0f);
        assertTrue(TargetCrystalGeometry.edgeHalfWidth(0.2f, 10.0f)
                > TargetCrystalGeometry.edgeHalfWidth(0.2f, 5.0f));
    }

    @Test
    void fresnelEdgeRibbonWidthStaysInScreenPixelsAcrossZoomAndResolution() {
        float scale = 0.23f;
        float distance = 8.0f;
        float normal = TargetCrystalGeometry.edgeHalfWidth(scale, distance, 1.4f, 1080);
        float zoomed = TargetCrystalGeometry.edgeHalfWidth(scale, distance, 5.6f, 1080);
        float highResolution = TargetCrystalGeometry.edgeHalfWidth(scale, distance, 1.4f, 2160);
        assertEquals(4.0f, normal / zoomed, 1.0e-4f);
        assertEquals(2.0f, normal / highResolution, 1.0e-4f);
        float pixels = normal * 1.4f * 1080.0f / (2.0f * distance);
        assertEquals(3.2f + 18.0f * scale, pixels, 1.0e-3f);
    }

    @Test
    void emissiveHaloBillboardIsElongatedAndBoundedAroundCrystalAxis() {
        var crystal = instances(9, 0.6f, 1.8f).getFirst();
        Vec3 cameraPos = new Vec3(2.0, 2.0, -5.0);
        Vec3 center = crystal.worldCenter(Vec3.ZERO, 0.4f);
        Vec3 axis = crystal.worldAxis(0.4f, 0.5f);
        float axisExtent = crystal.haloAxisHalfExtent(1.0f, 0.5f);
        float crossExtent = crystal.haloCrossHalfExtent(1.0f, 0.5f);
        assertTrue(axisExtent > crossExtent);
        assertTrue(crossExtent > TargetCrystalGeometry.BASE_SIZE);
        try (MeshBuilder halo = new MeshBuilder(DefaultVertexFormat.POSITION_TEX_COLOR,
                PrimitiveTopology.TRIANGLES)) {
            halo.beginWorld(Vec3.ZERO);
            TargetCrystalGeometry.appendHaloBillboard(halo, center, axis,
                    axisExtent, crossExtent, cameraPos, 0x40AABBCC);
            halo.end();
            assertEquals(4, halo.getVertexCount());
            assertEquals(6, halo.getIndicesCount());
            int stride = halo.getVertexStride();
            assertEquals(24, stride, "POSITION_TEX_COLOR vertex stride");
            ByteBuffer vertices = halo.vertexBufferView();
            ByteBuffer indices = halo.indexBufferView();
            Vector3f[] p = new Vector3f[4];
            for (int v = 0; v < 4; v++) {
                int off = v * stride;
                p[v] = new Vector3f(vertices.getFloat(off), vertices.getFloat(off + 4),
                        vertices.getFloat(off + 8));
                assertEquals(0x40, vertices.get(off + 23) & 0xFF);
            }
            assertEquals(0, indices.getInt(0));
            assertEquals(1, indices.getInt(4));
            assertEquals(2, indices.getInt(8));
            assertEquals(2, indices.getInt(12));
            assertEquals(3, indices.getInt(16));
            assertEquals(0, indices.getInt(20));
            float horizontal = new Vector3f(p[1]).sub(p[0]).length();
            float vertical = new Vector3f(p[3]).sub(p[0]).length();
            assertEquals(2.0f * crossExtent, horizontal, 2e-3f);
            assertEquals(2.0f * axisExtent, vertical, 2e-3f);
            Vector3f avg = new Vector3f();
            for (var vertex : p) avg.add(vertex);
            avg.div(4.0f);
            assertEquals((float) center.x, avg.x, 1e-4f);
            assertEquals((float) center.y, avg.y, 1e-4f);
            assertEquals((float) center.z, avg.z, 1e-4f);
            Vector3f view = new Vector3f((float) (cameraPos.x - center.x),
                    (float) (cameraPos.y - center.y), (float) (cameraPos.z - center.z)).normalize();
            float plane = p[0].dot(view);
            for (var vertex : p) assertEquals(plane, vertex.dot(view), 2e-4f);
        }
        assertEquals(0.0f, TargetCrystalGeometry.haloOpacity(0.0f));
        assertEquals(TargetCrystalGeometry.HALO_PEAK_OPACITY,
                TargetCrystalGeometry.haloOpacity(1.0f), 1e-6f);
        assertEquals(TargetCrystalGeometry.HALO_MAX_OPACITY,
                TargetCrystalGeometry.haloOpacity(2.0f), 1e-6f);
        assertEquals(0.0f, TargetCrystalGeometry.haloOpacity(Float.NaN));
    }

    @Test
    void modeIdHitAndZeroIntensityTravelInVertexAttributes() {
        var instance = instances(1, 0.6f, 1.8f).getFirst();
        for (var finish : TargetCrystalGeometry.Finish.values()) {
            for (float intensity : new float[]{0.0f, 0.85f, 2.0f}) {
                try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS2,
                        PrimitiveTopology.TRIANGLES)) {
                    mesh.beginWorld(Vec3.ZERO);
                    TargetCrystalGeometry.appendMaterialGeometry(mesh, Vec3.ZERO, instance, 0.0f,
                            0xFF112233, 2.0f, 0, 0.6f, 1.0f, finish, intensity);
                    mesh.end();
                    var vertices = mesh.vertexBufferView();
                    assertEquals(finish.id, vertices.getFloat(28));
                    assertEquals(0.6f, vertices.getFloat(32));
                    assertEquals(intensity, vertices.getFloat(36));
                    assertEquals((byte) 0x11, vertices.get(20));
                    assertEquals((byte) 0x22, vertices.get(21));
                    assertEquals((byte) 0x33, vertices.get(22));
                }
            }
        }
    }

    @Test
    void crystalFacesAndEdgeRibbonsKeepTheirShapeNearTheWorldBorder() {
        var crystal = instances(1, 0.6f, 1.8f).getFirst();
        Vec3 far = new Vec3(29_000_000.0, 64.0, -29_000_000.0);
        for (boolean edges : new boolean[]{false, true}) {
            float[] local = crystalPositions(crystal, Vec3.ZERO, edges);
            float[] remote = crystalPositions(crystal, far, edges);
            assertArrayEquals(local, remote, 1.0e-5f, edges ? "edge ribbons" : "facets");
        }
        Vec3 center = crystal.worldCenter(Vec3.ZERO, 0.4f);
        assertEquals(0.0, center.distanceTo(crystal.worldCenter(far, 0.4f).subtract(far)), 1.0e-6);
    }

    private static float[] crystalPositions(TargetCrystalGeometry.Instance crystal, Vec3 target, boolean edges) {
        try (MeshBuilder mesh = new MeshBuilder(CombatantVertexFormats.POS3_TEXTURE_COLOR_PARAMS2,
                PrimitiveTopology.TRIANGLES)) {
            Vec3 camera = target.add(2.0, 1.5, -4.0);
            mesh.beginWorld(camera);
            if (edges) {
                TargetCrystalGeometry.appendEdgeRibbons(mesh, target, crystal, 0.4f, 1.25f, 1.0f,
                        camera, 0xFF44AAEE, 0.0f, TargetCrystalGeometry.Finish.FRESNEL, 1.0f);
            } else {
                TargetCrystalGeometry.appendMaterialGeometry(mesh, target, crystal, 0.4f,
                        0xFF44AAEE, 1.25f, 0, 0.0f, 1.0f, TargetCrystalGeometry.Finish.FRESNEL, 1.0f);
            }
            mesh.end();
            assertEquals(edges ? TargetCrystalGeometry.EDGE_VERTICES_PER_CRYSTAL
                    : TargetCrystalGeometry.VERTICES_PER_CRYSTAL, mesh.getVertexCount());
            ByteBuffer vertices = mesh.vertexBufferView();
            float[] positions = new float[mesh.getVertexCount() * 3];
            for (int i = 0; i < positions.length; i++) {
                positions[i] = vertices.getFloat(i / 3 * mesh.getVertexStride() + i % 3 * Float.BYTES);
            }
            return positions;
        }
    }

    private static boolean isCorner(float u, float v) {
        return (u == 0.0f || u == 1.0f) && (v == 0.0f || v == 1.0f);
    }

    private static boolean validCapBarycentric(float u, float v) {
        if (u < -1e-5f || u > 1.0f + 1e-5f || v < -1e-5f || v > 1.0f + 1e-5f) return false;
        float l0 = 1.0f - u - 0.5f * v;
        float l1 = u - 0.5f * v;
        float l2 = v;
        return l0 >= -1e-4f && l1 >= -1e-4f && l2 >= -1e-4f;
    }

    private static List<TargetCrystalGeometry.Instance> instances(int count, float width, float height) {
        return TargetCrystalGeometry.layout(count, 1.0f, width, height).stream()
                .map(p -> new TargetCrystalGeometry.Instance(p.position(), p.rotation(), p.sizeScale(), p.phase()))
                .toList();
    }
}
