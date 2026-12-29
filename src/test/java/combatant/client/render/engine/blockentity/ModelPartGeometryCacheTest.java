/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModelPartGeometryCacheTest {
    private static final int LIGHT = 0x00F000A0;
    private static final int OVERLAY = 0x00120034;
    private static final int TINT = 0xFF80C0E0;

    @Test
    void partGeometryMatchesVanillaAcrossPoseAndLightingChanges() {
        ModelPartGeometryCache cache = new ModelPartGeometryCache(8, 100_000);
        List<ModelPart.Cube> cubes = cubeParts(0f, 0f, 0f, 4f, 3f, 2f);
        ModelPart part = new ModelPart(cubes, Map.of());
        part.setPos(1.5f, -2.0f, 0.75f);
        part.setRotation(0.25f, -0.35f, 0.15f);
        part.xScale = 1.25f;
        part.yScale = 0.8f;
        part.zScale = 1.1f;

        List<Vertex> expected = vanilla(part, rootPose(), LIGHT, OVERLAY, TINT);
        assertFalse(expected.isEmpty());
        List<Vertex> first = cached(cache, part, cubes, rootPose(), LIGHT, OVERLAY, TINT);
        assertNotNull(first);
        assertTrue(cache.hasTemplate(part));
        assertEquals(1, cache.trackedParts());
        assertEquals(1, cache.cachedParts());
        assertEquals(expected.size(), cache.retainedVertices());
        assertGeometryEquals(expected, first);

        List<Vertex> repeated = cached(cache, part, cubes, rootPose(), LIGHT, OVERLAY, TINT);
        assertNotNull(repeated);
        assertGeometryEquals(expected, repeated);
        assertEquals(expected.size(), cache.retainedVertices());

        Consumer<PoseStack> movedRoot = pose -> {
            pose.translate(-4.0f, 2.25f, 0.5f);
            pose.rotateDegrees(Axis.XP, 28f);
            pose.rotateDegrees(Axis.ZP, -14f);
            pose.scale(0.85f, 1.15f, 1.0f);
        };
        List<Vertex> expectedMoved = vanilla(part, movedRoot, LIGHT, OVERLAY, TINT);
        List<Vertex> moved = cached(cache, part, cubes, movedRoot, LIGHT, OVERLAY, TINT);
        assertNotNull(moved);
        assertGeometryEquals(expectedMoved, moved);
        assertFalse(expected.equals(expectedMoved));

        part.setRotation(0.6f, 0.3f, -0.45f);
        List<Vertex> expectedRotated = vanilla(part, movedRoot, LIGHT, OVERLAY, TINT);
        List<Vertex> rotated = cached(cache, part, cubes, movedRoot, LIGHT, OVERLAY, TINT);
        assertNotNull(rotated);
        assertGeometryEquals(expectedRotated, rotated);
        assertEquals(expected.size(), cache.retainedVertices());

        List<Vertex> relit = cached(cache, part, cubes, movedRoot, ~LIGHT, ~OVERLAY, 0x40FFFFFF);
        assertNotNull(relit);
        assertGeometryEquals(vanilla(part, movedRoot, ~LIGHT, ~OVERLAY, 0x40FFFFFF), relit);
    }

    @Test
    void emptyAndOversizedPartsFailOpenWithoutWriting() {
        ModelPartGeometryCache cache = new ModelPartGeometryCache(4, 100_000);
        ModelPart empty = new ModelPart(List.of(), Map.of());
        RecordingConsumer consumer = new RecordingConsumer();
        assertFalse(cache.tryEmit(empty, List.of(), new PoseStack().last(), consumer, LIGHT, OVERLAY, TINT));
        assertTrue(consumer.vertices.isEmpty());
        assertEquals(0, cache.trackedParts());

        List<ModelPart.Cube> cubes = cubeParts(0f, 0f, 0f, 2f, 2f, 2f);
        ModelPart part = new ModelPart(cubes, Map.of());
        int vertices = vanilla(part, rootPose(), LIGHT, OVERLAY, TINT).size();
        ModelPartGeometryCache tooSmall = new ModelPartGeometryCache(4, vertices - 1);

        assertFalse(cached(tooSmall, part, cubes, rootPose(), LIGHT, OVERLAY, TINT) != null);
        assertFalse(cached(tooSmall, part, cubes, rootPose(), LIGHT, OVERLAY, TINT) != null);
        assertNull(cached(tooSmall, part, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertFalse(tooSmall.hasTemplate(part));
        assertEquals(0, tooSmall.cachedParts());
        assertEquals(0, tooSmall.retainedVertices());

        ModelPartGeometryCache exact = new ModelPartGeometryCache(4, vertices);
        List<Vertex> fits = cached(exact, part, cubes, rootPose(), LIGHT, OVERLAY, TINT);
        assertNotNull(fits);
        assertEquals(vertices, exact.retainedVertices());
        assertGeometryEquals(vanilla(part, rootPose(), LIGHT, OVERLAY, TINT), fits);
    }

    @Test
    void largePartCaptureGrowsRecorderAndMatchesVanilla() {
        ModelPartGeometryCache cache = new ModelPartGeometryCache(4, 100_000);
        List<ModelPart.Cube> cubes = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            cubes.addAll(cubeParts(i * 3f, 0f, 0f, 2f, 2f, 2f));
        }
        ModelPart part = new ModelPart(cubes, Map.of());
        List<Vertex> expected = vanilla(part, rootPose(), LIGHT, OVERLAY, TINT);
        assertTrue(expected.size() > 64);
        List<Vertex> retained = cached(cache, part, cubes, rootPose(), LIGHT, OVERLAY, TINT);
        assertNotNull(retained);
        assertGeometryEquals(expected, retained);
        assertTrue(cache.retainedVertices() > 64);
    }

    @Test
    void lruCapacityEvictionAndClearDropTemplates() {
        ModelPartGeometryCache cache = new ModelPartGeometryCache(2, 100_000);
        List<ModelPart.Cube> cubes = cubeParts(0f, 0f, 0f, 1f, 1f, 1f);
        ModelPart first = new ModelPart(cubes, Map.of());
        ModelPart second = new ModelPart(cubes, Map.of());
        ModelPart third = new ModelPart(cubes, Map.of());
        ModelPart fourth = new ModelPart(cubes, Map.of());

        assertNotNull(cached(cache, first, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertNotNull(cached(cache, second, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertTrue(cache.hasTemplate(first) && cache.hasTemplate(second));
        assertNotNull(cached(cache, first, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertNotNull(cached(cache, third, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertEquals(2, cache.trackedParts());
        assertTrue(cache.hasTemplate(first));
        assertFalse(cache.hasTemplate(second));
        assertTrue(cache.hasTemplate(third));

        assertNotNull(cached(cache, fourth, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(first));
        assertTrue(cache.hasTemplate(third) && cache.hasTemplate(fourth));

        long generation = cache.generation();
        cache.clear();
        assertTrue(cache.generation() > generation);
        assertEquals(0, cache.trackedParts());
        assertEquals(0, cache.cachedParts());
        assertEquals(0, cache.retainedVertices());
        assertNotEquals(0, cubes.size());
        List<Vertex> rebuilt = cached(cache, fourth, cubes, rootPose(), LIGHT, OVERLAY, TINT);
        assertNotNull(rebuilt);
        assertGeometryEquals(vanilla(fourth, rootPose(), LIGHT, OVERLAY, TINT), rebuilt);
    }

    @Test
    void vertexBudgetEvictsOldTemplatesToAdmitNewOnes() {
        List<ModelPart.Cube> cubes = cubeParts(0f, 0f, 0f, 2f, 1f, 1f);
        ModelPart probe = new ModelPart(cubes, Map.of());
        int perPart = vanilla(probe, rootPose(), LIGHT, OVERLAY, TINT).size();
        ModelPartGeometryCache cache = new ModelPartGeometryCache(8, perPart);
        ModelPart first = new ModelPart(cubes, Map.of());
        ModelPart second = new ModelPart(cubes, Map.of());

        assertNotNull(cached(cache, first, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertTrue(cache.hasTemplate(first));
        assertEquals(perPart, cache.retainedVertices());

        assertNotNull(cached(cache, second, cubes, rootPose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(first));
        assertTrue(cache.hasTemplate(second));
        assertEquals(perPart, cache.retainedVertices());
        assertEquals(1, cache.cachedParts());
    }

    private static List<ModelPart.Cube> cubeParts(float x, float y, float z, float w, float h, float d) {
        return CubeListBuilder.create().texOffs(0, 0).addBox(x, y, z, w, h, d)
                .getCubes().stream().map(definition -> definition.bake(64, 64)).toList();
    }

    private static Consumer<PoseStack> rootPose() {
        return pose -> {
            pose.translate(1.25f, -0.5f, 2.5f);
            pose.rotateDegrees(Axis.YP, 21f);
        };
    }

    private static List<Vertex> cached(ModelPartGeometryCache cache, ModelPart part,
                                       List<ModelPart.Cube> cubes, Consumer<PoseStack> rootPose,
                                       int light, int overlay, int tint) {
        PoseStack stack = new PoseStack();
        rootPose.accept(stack);
        stack.pushPose();
        part.translateAndRotate(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        boolean handled = cache.tryEmit(part, cubes, stack.last(), consumer, light, overlay, tint);
        stack.popPose();
        return handled ? consumer.vertices : null;
    }

    private static List<Vertex> vanilla(ModelPart part, Consumer<PoseStack> rootPose,
                                        int light, int overlay, int tint) {
        PoseStack stack = new PoseStack();
        rootPose.accept(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        part.render(stack, consumer, light, overlay, tint);
        return consumer.vertices;
    }

    private static void assertGeometryEquals(List<Vertex> expected, List<Vertex> actual) {
        assertNotNull(actual);
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            Vertex left = expected.get(i);
            Vertex right = actual.get(i);
            assertEquals(left.color, right.color, "color at vertex " + i);
            assertEquals(left.overlay, right.overlay, "overlay at vertex " + i);
            assertEquals(left.light, right.light, "light at vertex " + i);
            assertEquals(left.u, right.u, 1.0e-4f, "u at vertex " + i);
            assertEquals(left.v, right.v, 1.0e-4f, "v at vertex " + i);
            assertEquals(left.x, right.x, 1.0e-4f, "x at vertex " + i);
            assertEquals(left.y, right.y, 1.0e-4f, "y at vertex " + i);
            assertEquals(left.z, right.z, 1.0e-4f, "z at vertex " + i);
            assertEquals(left.nx, right.nx, 1.0e-4f, "nx at vertex " + i);
            assertEquals(left.ny, right.ny, 1.0e-4f, "ny at vertex " + i);
            assertEquals(left.nz, right.nz, 1.0e-4f, "nz at vertex " + i);
        }
    }

    private record Vertex(float x, float y, float z, int color, float u, float v,
                          int overlay, int light, float nx, float ny, float nz) { }

    private static final class RecordingConsumer implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v,
                              int overlay, int light, float nx, float ny, float nz) {
            vertices.add(new Vertex(x, y, z, color, u, v, overlay, light, nx, ny, nz));
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int packedColor) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
