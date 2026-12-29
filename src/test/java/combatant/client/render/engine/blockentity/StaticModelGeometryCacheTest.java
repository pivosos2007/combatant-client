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
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.object.book.BookModel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

final class StaticModelGeometryCacheTest {
    private static final int LIGHT = 0x00F000A0;
    private static final int OVERLAY = 0x00120034;
    private static final int TINT = 0xFF80C0E0;

    @Test
    void stableModelGeometryIsRetainedAndMatchesVanilla() {
        StaticModelGeometryCache cache = new StaticModelGeometryCache(8, 100_000);
        TestModel model = new TestModel();
        List<Vertex> expected = vanilla(model, 0.5f, pose(), LIGHT, OVERLAY, TINT);
        assertFalse(expected.isEmpty());

        assertNull(renderCached(cache, model, 0.5f, pose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(model));
        assertEquals(1, cache.trackedModels());
        assertEquals(0, cache.cachedModels());

        // First observation only records the part snapshot; the next identical pose captures.
        List<Vertex> retained = renderCached(cache, model, 0.5f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(retained);
        assertTrue(cache.hasTemplate(model));
        assertEquals(1, cache.cachedModels());
        assertEquals(expected.size(), cache.retainedVertices());
        assertGeometryEquals(expected, retained);

        // Same model, freshly allocated PoseStack with equal pose values still reuses geometry.
        List<Vertex> repeated = renderCached(cache, model, 0.5f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(repeated);
        assertGeometryEquals(expected, repeated);

        // A new root pose transforms the retained model-local template rather than recapturing.
        Consumer<PoseStack> movedPose = pose -> {
            pose.translate(-3.25f, 4.5f, 0.75f);
            pose.rotateDegrees(Axis.YP, 63f);
            pose.rotateDegrees(Axis.XP, -17f);
            pose.scale(1.5f, 0.75f, 1.25f);
        };
        List<Vertex> expectedMoved = vanilla(model, 0.5f, movedPose, LIGHT, OVERLAY, TINT);
        List<Vertex> retainedMoved = renderCached(cache, model, 0.5f, movedPose, LIGHT, OVERLAY, TINT);
        assertNotNull(retainedMoved);
        assertGeometryEquals(expectedMoved, retainedMoved);
        assertFalse(expected.equals(expectedMoved));
        assertEquals(1, cache.cachedModels());

        // Light, overlay and tint are replay parameters, not baked into the template.
        List<Vertex> relit = renderCached(cache, model, 0.5f, movedPose, ~LIGHT, ~OVERLAY, 0x40FFFFFF);
        assertNotNull(relit);
        assertGeometryEquals(vanilla(model, 0.5f, movedPose, ~LIGHT, ~OVERLAY, 0x40FFFFFF), relit);
    }

    @Test
    void dynamicPoseAndVisibilityChangesInvalidateTemplateAndFallBack() {
        StaticModelGeometryCache cache = new StaticModelGeometryCache(4, 100_000);
        TestModel model = new TestModel();
        assertNull(renderCached(cache, model, 0.25f, pose(), LIGHT, OVERLAY, TINT));
        List<Vertex> first = renderCached(cache, model, 0.25f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(first);
        assertTrue(cache.hasTemplate(model));

        // Changing a child rotation invalidates the template; this frame must use vanilla.
        assertNull(renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(model));
        assertEquals(0, cache.retainedVertices());
        List<Vertex> changed = renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(changed);
        assertGeometryEquals(vanilla(model, 0.75f, pose(), LIGHT, OVERLAY, TINT), changed);
        assertFalse(java.util.Arrays.equals(geometryAsArray(first), geometryAsArray(changed)));

        // Visibility is part of the snapshot: hiding the part cannot replay visible geometry.
        model.setHeadVisible(false);
        assertNull(renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(model));
        List<Vertex> hidden = renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(hidden);
        assertGeometryEquals(vanilla(model, 0.75f, pose(), LIGHT, OVERLAY, TINT), hidden);
        assertTrue(hidden.size() < changed.size());

        // Showing the part again invalidates once more and never resurrects the older template.
        model.setHeadVisible(true);
        assertNull(renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT));
        List<Vertex> restored = renderCached(cache, model, 0.75f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(restored);
        assertGeometryEquals(vanilla(model, 0.75f, pose(), LIGHT, OVERLAY, TINT), restored);
        assertEquals(changed.size(), restored.size());
    }

    @Test
    void capacityEvictsOldestEntryAndClearDropsAllTemplates() {
        StaticModelGeometryCache cache = new StaticModelGeometryCache(2, 100_000);
        TestModel first = new TestModel();
        TestModel second = new TestModel();
        TestModel third = new TestModel();

        assertNull(renderCached(cache, first, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertNotNull(renderCached(cache, first, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertNull(renderCached(cache, second, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertNotNull(renderCached(cache, second, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertTrue(cache.hasTemplate(first) && cache.hasTemplate(second));

        // Touch the first entry so the second becomes the oldest template.
        assertNotNull(renderCached(cache, first, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertNull(renderCached(cache, third, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertEquals(2, cache.trackedModels());
        assertTrue(cache.hasTemplate(first));
        assertFalse(cache.hasTemplate(second));
        assertFalse(cache.hasTemplate(third));

        // Third must be cached before another new model can evict the oldest cached entry.
        assertNotNull(renderCached(cache, third, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertTrue(cache.hasTemplate(third));
        TestModel fourth = new TestModel();
        assertNull(renderCached(cache, fourth, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        assertEquals(2, cache.trackedModels());
        assertFalse(cache.hasTemplate(first));
        assertTrue(cache.hasTemplate(third));

        long generation = cache.generation();
        cache.clear();
        assertTrue(cache.generation() > generation);
        assertEquals(0, cache.trackedModels());
        assertEquals(0, cache.cachedModels());
        assertEquals(0, cache.retainedVertices());

        // The new generation rebuilds its own pose observation instead of reusing stale state.
        assertNull(renderCached(cache, first, 0.1f, pose(), LIGHT, OVERLAY, TINT));
        List<Vertex> rebuilt = renderCached(cache, first, 0.1f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(rebuilt);
        assertTrue(cache.hasTemplate(first));
        assertGeometryEquals(vanilla(first, 0.1f, pose(), LIGHT, OVERLAY, TINT), rebuilt);
    }

    @Test
    void vertexBudgetRejectsOversizedTemplateWithoutRetryingEveryFrame() {
        StaticModelGeometryCache probe = new StaticModelGeometryCache(4, 100_000);
        TestModel sample = new TestModel();
        vanilla(sample, 0.2f, pose(), LIGHT, OVERLAY, TINT);
        List<Vertex> expected = vanilla(sample, 0.2f, pose(), LIGHT, OVERLAY, TINT);
        int vertices = expected.size();
        assertTrue(vertices > 0);

        StaticModelGeometryCache tooSmall = new StaticModelGeometryCache(4, vertices - 1);
        TestModel model = new TestModel();
        assertNull(renderCached(tooSmall, model, 0.2f, pose(), LIGHT, OVERLAY, TINT));
        assertNull(renderCached(tooSmall, model, 0.2f, pose(), LIGHT, OVERLAY, TINT));
        assertNull(renderCached(tooSmall, model, 0.2f, pose(), LIGHT, OVERLAY, TINT));
        assertFalse(tooSmall.hasTemplate(model));
        assertEquals(0, tooSmall.cachedModels());
        assertEquals(0, tooSmall.retainedVertices());

        StaticModelGeometryCache exact = new StaticModelGeometryCache(4, vertices);
        TestModel exactModel = new TestModel();
        assertNull(renderCached(exact, exactModel, 0.2f, pose(), LIGHT, OVERLAY, TINT));
        List<Vertex> retained = renderCached(exact, exactModel, 0.2f, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(retained);
        assertEquals(vertices, exact.retainedVertices());
        assertGeometryEquals(expected, retained);
    }

    @Test
    void lecternBookStaticStateIsRetainedWhileAnimatedStateFallsBack() {
        StaticModelGeometryCache cache = new StaticModelGeometryCache(4, 100_000);
        BookModel book = new BookModel(BookModel.createBodyLayer().bakeRoot());
        BookModel.State lecternState = BookModel.State.forAnimation(0f, 0.1f, 0.9f, 1.2f);

        List<Vertex> expected = vanillaBook(book, lecternState, pose(), LIGHT, OVERLAY, TINT);
        assertFalse(expected.isEmpty());
        assertTrue(expected.size() > 64);
        assertNull(renderCachedBook(cache, book, lecternState, pose(), LIGHT, OVERLAY, TINT));
        List<Vertex> retained = renderCachedBook(cache, book, lecternState, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(retained);
        assertTrue(cache.hasTemplate(book));
        assertEquals(expected.size(), cache.retainedVertices());
        assertGeometryEquals(expected, retained);

        BookModel.State animated = BookModel.State.forAnimation(0.75f, 0.3f, 0.5f, 0.8f);
        assertNull(renderCachedBook(cache, book, animated, pose(), LIGHT, OVERLAY, TINT));
        assertFalse(cache.hasTemplate(book));
        List<Vertex> changed = renderCachedBook(cache, book, animated, pose(), LIGHT, OVERLAY, TINT);
        assertNotNull(changed);
        assertGeometryEquals(vanillaBook(book, animated, pose(), LIGHT, OVERLAY, TINT), changed);
    }

    private static List<Vertex> renderCachedBook(StaticModelGeometryCache cache, BookModel model,
                                                  BookModel.State state, Consumer<PoseStack> pose,
                                                  int light, int overlay, int tint) {
        model.setupAnim(state);
        PoseStack stack = new PoseStack();
        pose.accept(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        boolean handled = cache.tryRender(model, stack, consumer, light, overlay, tint);
        return handled ? consumer.vertices : null;
    }

    private static List<Vertex> vanillaBook(BookModel model, BookModel.State state, Consumer<PoseStack> pose,
                                            int light, int overlay, int tint) {
        model.setupAnim(state);
        PoseStack stack = new PoseStack();
        pose.accept(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        model.renderToBuffer(stack, consumer, light, overlay, tint);
        return consumer.vertices;
    }

    private static Consumer<PoseStack> pose() {
        return pose -> {
            pose.translate(1.25f, -0.5f, 2.5f);
            pose.rotateDegrees(Axis.YP, 21f);
        };
    }

    private static List<Vertex> renderCached(StaticModelGeometryCache cache, TestModel model,
                                             float angle, Consumer<PoseStack> pose,
                                             int light, int overlay, int tint) {
        model.setupAnim(angle);
        PoseStack stack = new PoseStack();
        pose.accept(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        boolean handled = cache.tryRender(model, stack, consumer, light, overlay, tint);
        return handled ? consumer.vertices : null;
    }

    private static List<Vertex> vanilla(TestModel model, float angle, Consumer<PoseStack> pose,
                                        int light, int overlay, int tint) {
        model.setupAnim(angle);
        PoseStack stack = new PoseStack();
        pose.accept(stack);
        RecordingConsumer consumer = new RecordingConsumer();
        model.renderToBuffer(stack, consumer, light, overlay, tint);
        return consumer.vertices;
    }

    private static float[] geometryAsArray(List<Vertex> vertices) {
        float[] values = new float[vertices.size() * 8];
        int index = 0;
        for (Vertex vertex : vertices) {
            values[index++] = vertex.x;
            values[index++] = vertex.y;
            values[index++] = vertex.z;
            values[index++] = vertex.nx;
            values[index++] = vertex.ny;
            values[index++] = vertex.nz;
            values[index++] = vertex.u;
            values[index++] = vertex.v;
        }
        return values;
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
            assertEquals(left.u, right.u, "u at vertex " + i);
            assertEquals(left.v, right.v, "v at vertex " + i);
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

    private static final class TestModel extends Model<Float> {
        private final ModelPart head;
        private boolean headVisible = true;

        TestModel() {
            super(layer(), identifier -> null);
            this.head = root().getChild("head");
        }

        private static ModelPart layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("body",
                    CubeListBuilder.create().texOffs(0, 0).addBox(-2f, -3f, -1f, 4f, 2f, 2f),
                    PartPose.offset(0f, 1f, 0f));
            root.addOrReplaceChild("head",
                    CubeListBuilder.create().texOffs(16, 0).addBox(-1f, -2f, -1f, 2f, 2f, 2f),
                    PartPose.offsetAndRotation(0f, -3f, 0f, 0.2f, 0.3f, 0.1f));
            return LayerDefinition.create(mesh, 64, 64).bakeRoot();
        }

        @Override
        public void setupAnim(Float angle) {
            super.setupAnim(angle);
            root().getChild("head").yRot = angle == null ? 0f : angle;
            root().getChild("head").visible = headVisible;
        }

        void setHeadVisible(boolean visible) {
            this.headVisible = visible;
            this.head.visible = visible;
        }
    }
}
