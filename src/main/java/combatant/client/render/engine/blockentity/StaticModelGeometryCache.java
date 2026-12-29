/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Bounded render-thread cache of posed model geometry for repeated model submissions.
 * Geometry is captured in model-local space only after two consecutive observations
 * have identical {@link ModelPart} transforms, then replayed with the current root pose,
 * light, overlay and tint. Dynamic models keep the vanilla immediate path. Cache entries
 * are identity-bound to the model instance and released by resource reload generations.
 */
public final class StaticModelGeometryCache {
    public static final int DEFAULT_MAX_MODELS = 64;
    public static final int DEFAULT_MAX_TOTAL_VERTICES = 65_536;
    private static final int MAX_PARTS = 4_096;
    private static final int PART_FIELDS = 11;
    private static final int VERTEX_STRIDE = 8;
    private static final int INITIAL_CAPTURE_VERTICES = 64;
    private static final StaticModelGeometryCache GLOBAL = new StaticModelGeometryCache();
    private static boolean capturingTemplate;

    private final int maxModels;
    private final int maxTotalVertices;
    private final IdentityHashMap<Model<?>, Entry> entries = new IdentityHashMap<>();
    private volatile long invalidation;
    private long stateInvalidation = Long.MIN_VALUE;
    private @Nullable State state;
    private @Nullable Entry head;
    private @Nullable Entry tail;
    private int retainedVertices;

    public StaticModelGeometryCache() {
        this(DEFAULT_MAX_MODELS, DEFAULT_MAX_TOTAL_VERTICES);
    }

    public StaticModelGeometryCache(int maxModels, int maxTotalVertices) {
        if (maxModels < 1) throw new IllegalArgumentException("maxModels must be positive");
        if (maxTotalVertices < 0) throw new IllegalArgumentException("maxTotalVertices must not be negative");
        this.maxModels = maxModels;
        this.maxTotalVertices = maxTotalVertices;
    }

    public static StaticModelGeometryCache global() {
        return GLOBAL;
    }

    /** True while the whole-model recorder walks parts; per-part caching stays out of that pass. */
    public static boolean isCapturingTemplate() {
        return capturingTemplate;
    }

    /** Drops all retained templates; safe to call from off-thread reload listeners. */
    public void clear() {
        invalidation++;
    }

    public long generation() {
        return invalidation;
    }

    /**
     * Replays a retained geometry template when the model pose is stable and unchanged.
     * Returns false before drawing anything so the caller must execute the vanilla path.
     * The first observation only records the pose; capture happens on the next match.
     */
    public boolean tryRender(Model<?> model, PoseStack poseStack, VertexConsumer consumer,
                             int lightCoords, int overlayCoords, int tintedColor) {
        if (model == null || poseStack == null || consumer == null) return false;
        ensureState();
        List<ModelPart> parts = model.allParts();
        if (parts == null || parts.size() > MAX_PARTS) {
            dropEntry(model);
            return false;
        }
        Entry entry = entries.get(model);
        if (entry == null) {
            if (entries.size() >= maxModels) evictOldest();
            entry = new Entry(model, parts.size() * PART_FIELDS);
            entries.put(model, entry);
            appendToTail(entry);
            writeSnapshot(entry.snapshot, parts);
            return false;
        }
        moveToTail(entry);
        if (!snapshotMatches(entry.snapshot, parts)) {
            dropTemplate(entry);
            entry.captureRejected = false;
            if (entry.snapshot.length != parts.size() * PART_FIELDS) {
                entry.snapshot = new float[parts.size() * PART_FIELDS];
            }
            writeSnapshot(entry.snapshot, parts);
            return false;
        }
        if (!entry.hasTemplate) {
            if (entry.captureRejected) return false;
            if (!captureTemplate(entry, model)) {
                entry.captureRejected = true;
                return false;
            }
        }
        replay(entry, poseStack, consumer, lightCoords, overlayCoords, tintedColor);
        return true;
    }

    public int trackedModels() {
        ensureState();
        return entries.size();
    }

    public int cachedModels() {
        ensureState();
        int count = 0;
        for (Entry entry : entries.values()) if (entry.hasTemplate) count++;
        return count;
    }

    public int retainedVertices() {
        ensureState();
        return retainedVertices;
    }

    public boolean hasTemplate(Model<?> model) {
        ensureState();
        Entry entry = model != null ? entries.get(model) : null;
        return entry != null && entry.hasTemplate;
    }

    private void ensureState() {
        if (state != null && stateInvalidation == invalidation) return;
        entries.clear();
        head = null;
        tail = null;
        retainedVertices = 0;
        state = new State();
        stateInvalidation = invalidation;
    }

    private boolean captureTemplate(Entry entry, Model<?> model) {
        int budget = maxTotalVertices - retainedVertices;
        if (budget < 0) budget = 0;
        Recorder recorder = new Recorder(budget);
        boolean previousCapture = capturingTemplate;
        capturingTemplate = true;
        try {
            model.root().render(new PoseStack(), recorder, 0, 0, 0);
        } finally {
            capturingTemplate = previousCapture;
        }
        if (recorder.overflow) return false;
        int count = recorder.count;
        entry.template = recorder.toArray();
        entry.posed = new float[count * VERTEX_STRIDE];
        entry.vertexCount = count;
        entry.hasTemplate = true;
        entry.hasPosed = false;
        retainedVertices += count;
        return true;
    }

    private void replay(Entry entry, PoseStack poseStack, VertexConsumer consumer,
                        int lightCoords, int overlayCoords, int tintedColor) {
        PoseStack.Pose pose = poseStack.last();
        Matrix4f rootPose = pose.pose();
        Matrix3f rootNormal = pose.normal();
        if (!entry.hasPosed || !entry.lastPose.equals(rootPose) || !entry.lastNormal.equals(rootNormal)) {
            State current = state;
            if (current == null) throw new IllegalStateException("Missing model geometry state");
            Vector3f position = current.position;
            Vector3f normal = current.normal;
            float[] template = entry.template;
            float[] posed = entry.posed;
            for (int i = 0; i < entry.vertexCount; i++) {
                int offset = i * VERTEX_STRIDE;
                rootPose.transformPosition(template[offset], template[offset + 1], template[offset + 2], position);
                pose.transformNormal(template[offset + 3], template[offset + 4], template[offset + 5], normal);
                posed[offset] = position.x;
                posed[offset + 1] = position.y;
                posed[offset + 2] = position.z;
                posed[offset + 3] = normal.x;
                posed[offset + 4] = normal.y;
                posed[offset + 5] = normal.z;
                posed[offset + 6] = template[offset + 6];
                posed[offset + 7] = template[offset + 7];
            }
            entry.lastPose.set(rootPose);
            entry.lastNormal.set(rootNormal);
            entry.hasPosed = true;
        }
        float[] posed = entry.posed;
        for (int i = 0; i < entry.vertexCount; i++) {
            int offset = i * VERTEX_STRIDE;
            consumer.addVertex(
                    posed[offset], posed[offset + 1], posed[offset + 2],
                    tintedColor,
                    posed[offset + 6], posed[offset + 7],
                    overlayCoords, lightCoords,
                    posed[offset + 3], posed[offset + 4], posed[offset + 5]
            );
        }
    }

    private static void writeSnapshot(float[] snapshot, List<ModelPart> parts) {
        int index = 0;
        for (ModelPart part : parts) {
            snapshot[index++] = part.x;
            snapshot[index++] = part.y;
            snapshot[index++] = part.z;
            snapshot[index++] = part.xRot;
            snapshot[index++] = part.yRot;
            snapshot[index++] = part.zRot;
            snapshot[index++] = part.xScale;
            snapshot[index++] = part.yScale;
            snapshot[index++] = part.zScale;
            snapshot[index++] = part.visible ? 1f : 0f;
            snapshot[index++] = part.skipDraw ? 1f : 0f;
        }
    }

    private static boolean snapshotMatches(float[] snapshot, List<ModelPart> parts) {
        if (snapshot.length != parts.size() * PART_FIELDS) return false;
        int index = 0;
        for (ModelPart part : parts) {
            if (!sameFloat(snapshot[index++], part.x)) return false;
            if (!sameFloat(snapshot[index++], part.y)) return false;
            if (!sameFloat(snapshot[index++], part.z)) return false;
            if (!sameFloat(snapshot[index++], part.xRot)) return false;
            if (!sameFloat(snapshot[index++], part.yRot)) return false;
            if (!sameFloat(snapshot[index++], part.zRot)) return false;
            if (!sameFloat(snapshot[index++], part.xScale)) return false;
            if (!sameFloat(snapshot[index++], part.yScale)) return false;
            if (!sameFloat(snapshot[index++], part.zScale)) return false;
            if (snapshot[index++] != (part.visible ? 1f : 0f)) return false;
            if (snapshot[index++] != (part.skipDraw ? 1f : 0f)) return false;
        }
        return true;
    }

    private static boolean sameFloat(float first, float second) {
        return Float.floatToRawIntBits(first) == Float.floatToRawIntBits(second);
    }

    private void dropEntry(Model<?> model) {
        Entry entry = entries.remove(model);
        if (entry == null) return;
        unlink(entry);
        dropTemplate(entry);
    }

    private void dropTemplate(Entry entry) {
        if (!entry.hasTemplate) return;
        retainedVertices -= entry.vertexCount;
        if (retainedVertices < 0) retainedVertices = 0;
        entry.template = null;
        entry.posed = null;
        entry.vertexCount = 0;
        entry.hasTemplate = false;
        entry.hasPosed = false;
    }

    private void evictOldest() {
        Entry oldest = head;
        if (oldest == null) return;
        entries.remove(oldest.model);
        unlink(oldest);
        dropTemplate(oldest);
    }

    private void appendToTail(Entry entry) {
        entry.prev = tail;
        entry.next = null;
        if (tail != null) tail.next = entry;
        else head = entry;
        tail = entry;
    }

    private void unlink(Entry entry) {
        if (entry.prev != null) entry.prev.next = entry.next;
        else if (head == entry) head = entry.next;
        if (entry.next != null) entry.next.prev = entry.prev;
        else if (tail == entry) tail = entry.prev;
        entry.prev = null;
        entry.next = null;
    }

    private void moveToTail(Entry entry) {
        if (entry == tail) return;
        unlink(entry);
        appendToTail(entry);
    }

    private static final class State {
        final Vector3f position = new Vector3f();
        final Vector3f normal = new Vector3f();
    }

    private static final class Entry {
        final Model<?> model;
        float[] snapshot;
        @Nullable float[] template;
        @Nullable float[] posed;
        int vertexCount;
        boolean hasTemplate;
        boolean hasPosed;
        boolean captureRejected;
        final Matrix4f lastPose = new Matrix4f();
        final Matrix3f lastNormal = new Matrix3f();
        @Nullable Entry prev;
        @Nullable Entry next;

        Entry(Model<?> model, int snapshotSize) {
            this.model = model;
            this.snapshot = new float[snapshotSize];
        }
    }

    /**
     * Captures the posed model-local stream emitted by {@link ModelPart#render}. Colors, light
     * and overlay are caller parameters during replay and are intentionally not stored.
     */
    private static final class Recorder implements VertexConsumer {
        private float[] buffer;
        private final int maxVertices;
        private int count;
        private boolean overflow;
        private boolean pending;
        private float x, y, z, u, v;

        Recorder(int maxVertices) {
            this.maxVertices = Math.max(0, maxVertices);
            this.buffer = new float[Math.min(Math.max(1, this.maxVertices), INITIAL_CAPTURE_VERTICES) * VERTEX_STRIDE];
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.pending = true;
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
            this.u = u;
            this.v = v;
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
            if (!pending || overflow) return this;
            pending = false;
            if (count >= maxVertices) {
                overflow = true;
                return this;
            }
            int offset = count * VERTEX_STRIDE;
            int required = offset + VERTEX_STRIDE;
            int limit = maxVertices * VERTEX_STRIDE;
            if (required > limit) {
                overflow = true;
                return this;
            }
            if (required > buffer.length) {
                int grown = (int) Math.min((long) Math.max(buffer.length, VERTEX_STRIDE) * 2L, limit);
                if (grown < required) grown = required;
                buffer = Arrays.copyOf(buffer, grown);
            }
            buffer[offset] = this.x;
            buffer[offset + 1] = this.y;
            buffer[offset + 2] = this.z;
            buffer[offset + 3] = x;
            buffer[offset + 4] = y;
            buffer[offset + 5] = z;
            buffer[offset + 6] = u;
            buffer[offset + 7] = v;
            count++;
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        float[] toArray() {
            return Arrays.copyOf(buffer, count * VERTEX_STRIDE);
        }
    }
}
