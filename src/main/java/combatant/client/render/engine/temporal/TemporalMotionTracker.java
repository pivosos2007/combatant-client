/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.temporal;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;

import java.util.WeakHashMap;

/** Frame-to-frame transform cache keyed by the actual scene object. */
final class TemporalMotionTracker {
    private final WeakHashMap<Entity, Entry> entities = new WeakHashMap<>();
    private final WeakHashMap<BlockEntity, Entry> blockEntities = new WeakHashMap<>();
    private long frameId = Long.MIN_VALUE;
    private long epoch = Long.MIN_VALUE;

    void beginFrame(long nextFrameId, long nextEpoch) {
        if (epoch != Long.MIN_VALUE && epoch != nextEpoch) {
            entities.clear();
            blockEntities.clear();
        }
        frameId = nextFrameId;
        epoch = nextEpoch;
    }

    TemporalMotionState captureEntity(Entity entity, EntityRenderState state) {
        return capture(entities, entity, state.x, state.y, state.z, TemporalMotionState.Source.ENTITY,
                TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                TemporalMotionState.DeformationHistory.UNAVAILABLE);
    }

    TemporalMotionState captureBlockEntity(BlockEntity blockEntity, BlockEntityRenderState state) {
        var pos = state.blockPos != null ? state.blockPos : blockEntity.getBlockPos();
        return capture(blockEntities, blockEntity, pos.getX(), pos.getY(), pos.getZ(), TemporalMotionState.Source.BLOCK_ENTITY,
                TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                TemporalMotionState.DeformationHistory.UNAVAILABLE);
    }

    void reset() {
        entities.clear();
        blockEntities.clear();
        frameId = Long.MIN_VALUE;
        epoch = Long.MIN_VALUE;
    }

    /** Package-visible for tests; translation coordinates are written into the entry's reusable scratch matrix. */
    private static boolean matchesTranslation(Matrix4f matrix, float x, float y, float z) {
        return matrix != null && matrix.m30() == x && matrix.m31() == y && matrix.m32() == z;
    }

    <T> TemporalMotionState capture(WeakHashMap<T, Entry> map,
                                    T key,
                                    double x,
                                    double y,
                                    double z,
                                    TemporalMotionState.Source source,
                                    TemporalMotionState.TransformCompleteness completeness,
                                    TemporalMotionState.DeformationHistory deformationHistory) {
        Entry entry = map.computeIfAbsent(key, ignored -> new Entry());
        if (entry.frameId == frameId && entry.frameState != null) return entry.frameState;

        boolean previousAvailable = entry.epoch == epoch
                && entry.frameId != Long.MIN_VALUE
                && entry.frameId == frameId - 1
                && entry.current != null;
        float fx = (float) x;
        float fy = (float) y;
        float fz = (float) z;
        if (previousAvailable && entry.frameState != null
                && entry.frameState.previousTransformAvailable()
                && matchesTranslation(entry.frameState.previousTransform(), fx, fy, fz)
                && matchesTranslation(entry.current, fx, fy, fz)) {
            entry.frameId = frameId;
            entry.epoch = epoch;
            return entry.frameState;
        }
        Matrix4f current = entry.scratch;
        if (current == null) current = new Matrix4f();
        current.translation(fx, fy, fz);
        // of() copies both matrices defensively, so the older matrix can be recycled as next frame's scratch.
        TemporalMotionState result = TemporalMotionState.of(
                current, previousAvailable ? entry.current : null,
                TemporalMotionState.CoordinateSpace.WORLD, completeness, deformationHistory, source);
        entry.scratch = entry.current;
        entry.current = current;
        entry.frameId = frameId;
        entry.epoch = epoch;
        entry.frameState = result;
        return result;
    }

    static final class Entry {
        Matrix4f current;
        Matrix4f scratch;
        long frameId = Long.MIN_VALUE;
        long epoch = Long.MIN_VALUE;
        TemporalMotionState frameState;
    }
}
