/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Bounded render-thread cache of per-{@link ModelPart} cube geometry in part-local space.
 * Parts whose pose matrix stays unchanged replay already posed vertices, while animated parts
 * reuse captured local cube vertices and only re-transform them with the current pose. This
 * keeps static and dynamic parts of the same model on one shared path. Entries are identity-
 * bound to the part instance and released by resource reload generations.
 */
public final class ModelPartGeometryCache {
    public static final int DEFAULT_MAX_PARTS = 2_048;
    public static final int DEFAULT_MAX_TOTAL_VERTICES = 65_536;
    private static final int VERTEX_STRIDE = 8;
    private static final int INITIAL_CAPTURE_VERTICES = 64;
    private static final ModelPartGeometryCache GLOBAL = new ModelPartGeometryCache();

    private final int maxParts;
    private final int maxTotalVertices;
    private final IdentityHashMap<ModelPart, Entry> entries = new IdentityHashMap<>();
    private volatile long invalidation;
    private long stateInvalidation = Long.MIN_VALUE;
    private @Nullable State state;
    private @Nullable Entry head;
    private @Nullable Entry tail;
    private int retainedVertices;

    public ModelPartGeometryCache() {
        this(DEFAULT_MAX_PARTS, DEFAULT_MAX_TOTAL_VERTICES);
    }

    public ModelPartGeometryCache(int maxParts, int maxTotalVertices) {
        if (maxParts < 1) throw new IllegalArgumentException("maxParts must be positive");
        if (maxTotalVertices < 0) throw new IllegalArgumentException("maxTotalVertices must not be negative");
        this.maxParts = maxParts;
        this.maxTotalVertices = maxTotalVertices;
    }

    public static ModelPartGeometryCache global() {
        return GLOBAL;
    }

    /** Drops all retained geometry; safe to call from off-thread reload listeners. */
    public void clear() {
        invalidation++;
    }

    public long generation() {
        return invalidation;
    }

    /**
     * Emits the part's cubes when its geometry can be served from the cache. Returns false
     * before writing anything when the part is rejected or has no drawable cubes, so the
     * caller must let the vanilla compile path run.
     */
    public boolean tryEmit(ModelPart part, List<ModelPart.Cube> cubes, PoseStack.Pose pose,
                           VertexConsumer consumer, int lightCoords, int overlayCoords, int tintedColor) {
        if (part == null || cubes == null || cubes.isEmpty() || pose == null || consumer == null) {
            return false;
        }
        ensureState();
        Entry entry = entries.get(part);
        if (entry == null) {
            if (entries.size() >= maxParts) evictOldest();
            entry = new Entry(part);
            entries.put(part, entry);
            appendToTail(entry);
            if (!capture(entry, cubes)) {
                entry.rejected = true;
                return false;
            }
        } else {
            moveToTail(entry);
            if (entry.rejected) return false;
        }
        emit(entry, pose, consumer, lightCoords, overlayCoords, tintedColor);
        return true;
    }

    public int trackedParts() {
        ensureState();
        return entries.size();
    }

    public int cachedParts() {
        ensureState();
        int count = 0;
        for (Entry entry : entries.values()) {
            if (entry.template != null) count++;
        }
        return count;
    }

    public int retainedVertices() {
        ensureState();
        return retainedVertices;
    }

    public boolean hasTemplate(ModelPart part) {
        ensureState();
        Entry entry = part != null ? entries.get(part) : null;
        return entry != null && entry.template != null;
    }

    private void ensureState() {
        if (state != null && stateInvalidation == invalidation) return;
        entries.clear();
        head = null;
        tail = null;
        retainedVertices = 0;
        State fresh = new State();
        state = fresh;
        stateInvalidation = invalidation;
    }

    private boolean capture(Entry entry, List<ModelPart.Cube> cubes) {
        State current = state;
        if (current == null) throw new IllegalStateException("Missing model part geometry state");
        Recorder recorder = new Recorder(maxTotalVertices);
        PoseStack.Pose identity = current.identity.last();
        for (int i = 0; i < cubes.size(); i++) {
            cubes.get(i).compile(identity, recorder, 0, 0, 0);
        }
        if (recorder.overflow || recorder.count == 0) return false;
        int count = recorder.count;
        if (count > maxTotalVertices) return false;
        while (retainedVertices + count > maxTotalVertices && head != null && head != entry) {
            evictOldest();
        }
        if (retainedVertices + count > maxTotalVertices) return false;
        entry.template = recorder.toArray();
        entry.posed = new float[count * VERTEX_STRIDE];
        entry.vertexCount = count;
        entry.hasPosed = false;
        entry.rejected = false;
        retainedVertices += count;
        return true;
    }

    private void emit(Entry entry, PoseStack.Pose pose, VertexConsumer consumer,
                      int lightCoords, int overlayCoords, int tintedColor) {
        Matrix4f poseMatrix = pose.pose();
        Matrix3f normalMatrix = pose.normal();
        if (!entry.hasPosed || !entry.lastPose.equals(poseMatrix)
                || !entry.lastNormal.equals(normalMatrix)) {
            State current = state;
            if (current == null) throw new IllegalStateException("Missing model part geometry state");
            Vector3f position = current.position;
            Vector3f normal = current.normal;
            float[] template = entry.template;
            float[] posed = entry.posed;
            for (int i = 0; i < entry.vertexCount; i++) {
                int offset = i * VERTEX_STRIDE;
                poseMatrix.transformPosition(template[offset], template[offset + 1], template[offset + 2],
                        position);
                pose.transformNormal(template[offset + 3], template[offset + 4], template[offset + 5],
                        normal);
                posed[offset] = position.x;
                posed[offset + 1] = position.y;
                posed[offset + 2] = position.z;
                posed[offset + 3] = normal.x;
                posed[offset + 4] = normal.y;
                posed[offset + 5] = normal.z;
                posed[offset + 6] = template[offset + 6];
                posed[offset + 7] = template[offset + 7];
            }
            entry.lastPose.set(poseMatrix);
            entry.lastNormal.set(normalMatrix);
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

    private void evictOldest() {
        Entry oldest = head;
        if (oldest == null) return;
        entries.remove(oldest.part);
        unlink(oldest);
        dropTemplate(oldest);
    }

    private void dropTemplate(Entry entry) {
        if (entry.template == null) return;
        retainedVertices -= entry.vertexCount;
        if (retainedVertices < 0) retainedVertices = 0;
        entry.template = null;
        entry.posed = null;
        entry.vertexCount = 0;
        entry.hasPosed = false;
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
        final PoseStack identity = new PoseStack();
    }

    private static final class Entry {
        final ModelPart part;
        @Nullable float[] template;
        @Nullable float[] posed;
        int vertexCount;
        boolean hasPosed;
        boolean rejected;
        final Matrix4f lastPose = new Matrix4f();
        final Matrix3f lastNormal = new Matrix3f();
        @Nullable Entry prev;
        @Nullable Entry next;

        Entry(ModelPart part) {
            this.part = part;
        }
    }

    /** Captures the local-space vertex stream emitted by {@code ModelPart.Cube.compile}. */
    private static final class Recorder implements VertexConsumer {
        private float[] buffer;
        private final int maxVertices;
        private int count;
        private boolean overflow;
        private boolean pending;
        private float x, y, z, u, v;

        Recorder(int maxVertices) {
            this.maxVertices = Math.max(0, maxVertices);
            int initial = Math.min(Math.max(1, this.maxVertices), INITIAL_CAPTURE_VERTICES);
            this.buffer = new float[initial * VERTEX_STRIDE];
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
            if (required > buffer.length) {
                int grown = (int) Math.min((long) Math.max(buffer.length, VERTEX_STRIDE) * 2L,
                        (long) maxVertices * VERTEX_STRIDE);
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
