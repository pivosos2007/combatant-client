/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.temporal;

import java.lang.reflect.Field;
import java.util.WeakHashMap;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TemporalMotionTrackerTest {
    private static final TemporalMotionState.TransformCompleteness TRANSLATION_ONLY =
            TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY;
    private static final TemporalMotionState.DeformationHistory UNAVAILABLE =
            TemporalMotionState.DeformationHistory.UNAVAILABLE;

    private static <T> TemporalMotionState capture(TemporalMotionTracker tracker,
                                                   WeakHashMap<T, TemporalMotionTracker.Entry> map,
                                                   T key, double x, double y, double z,
                                                   TemporalMotionState.Source source) {
        return tracker.capture(map, key, x, y, z, source, TRANSLATION_ONLY, UNAVAILABLE);
    }

    private static void assertTranslation(Matrix4f matrix, float x, float y, float z) {
        assertNotNull(matrix);
        Vector3f translation = matrix.getTranslation(new Vector3f());
        assertEquals(x, translation.x, 0.0f);
        assertEquals(y, translation.y, 0.0f);
        assertEquals(z, translation.z, 0.0f);
    }

    @Test
    void sameEntityTracksPreviousFrameAndReusesEntryBuffers() {
        TemporalMotionTracker tracker = new TemporalMotionTracker();
        WeakHashMap<String, TemporalMotionTracker.Entry> map = new WeakHashMap<>();
        tracker.beginFrame(10L, 7L);

        TemporalMotionState first = tracker.capture(map, "entity", 1.0, 2.0, 3.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertEquals(1, map.size());
        assertNull(first.previousTransform());
        assertFalse(first.previousTransformAvailable());
        assertFalse(first.objectMotionAvailable());
        assertTranslation(first.currentTransform(), 1f, 2f, 3f);

        TemporalMotionState duplicate = tracker.capture(map, "entity", 9.0, 9.0, 9.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertSame(first, duplicate, "A duplicate capture in the same frame returns the retained state");
        assertTranslation(first.currentTransform(), 1f, 2f, 3f);

        tracker.beginFrame(11L, 7L);
        TemporalMotionState second = tracker.capture(map, "entity", 4.0, 5.0, 6.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertNotNull(second.previousTransform());
        assertTrue(second.previousTransformAvailable());
        assertTrue(second.objectMotionAvailable());
        assertFalse(second.motionAvailable(), "Deformation history is unavailable for translations");
        assertTranslation(second.currentTransform(), 4f, 5f, 6f);
        assertTranslation(second.previousTransform(), 1f, 2f, 3f);
        assertNotSame(first.currentTransform(), second.previousTransform(),
                "States retain defensive snapshots rather than tracker buffers");
        assertEquals(TemporalMotionState.CoordinateSpace.WORLD, second.coordinateSpace());
        assertEquals(TemporalMotionState.Source.ENTITY, second.source());
        assertEquals(TRANSLATION_ONLY, second.transformCompleteness());
        assertEquals(UNAVAILABLE, second.deformationHistory());

        tracker.beginFrame(12L, 7L);
        TemporalMotionState third = tracker.capture(map, "entity", 7.0, 8.0, 9.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertTranslation(third.currentTransform(), 7f, 8f, 9f);
        assertTranslation(third.previousTransform(), 4f, 5f, 6f);

        // Mutating matrices exposed by older states must not corrupt the tracker's recycled buffers.
        first.currentTransform().translation(100f, 100f, 100f);
        second.previousTransform().translation(-100f, -100f, -100f);
        tracker.beginFrame(13L, 7L);
        TemporalMotionState fourth = tracker.capture(map, "entity", 0.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertTranslation(fourth.currentTransform(), 0f, 0f, 0f);
        assertTranslation(fourth.previousTransform(), 7f, 8f, 9f);
        assertEquals(1, map.size());

        tracker.beginFrame(14L, 7L);
        TemporalMotionState fifth = tracker.capture(map, "entity", 2.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertTranslation(fifth.previousTransform(), 0f, 0f, 0f);
    }

    @Test
    void entriesAreIndependentAndNonConsecutiveFramesResetPrevious() {
        TemporalMotionTracker tracker = new TemporalMotionTracker();
        WeakHashMap<String, TemporalMotionTracker.Entry> map = new WeakHashMap<>();
        tracker.beginFrame(1L, 3L);
        TemporalMotionState a1 = tracker.capture(map, "a", 1.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        TemporalMotionState b1 = tracker.capture(map, "b", 0.0, 1.0, 0.0,
                TemporalMotionState.Source.BLOCK_ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertEquals(2, map.size());
        assertTranslation(a1.currentTransform(), 1f, 0f, 0f);
        assertTranslation(b1.currentTransform(), 0f, 1f, 0f);
        assertEquals(TemporalMotionState.Source.BLOCK_ENTITY, b1.source());

        tracker.beginFrame(3L, 3L); // Frame 2 was skipped.
        TemporalMotionState a3 = tracker.capture(map, "a", 2.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertNull(a3.previousTransform());
        assertFalse(a3.previousTransformAvailable());
        assertTranslation(a3.currentTransform(), 2f, 0f, 0f);

        tracker.beginFrame(4L, 3L);
        TemporalMotionState a4 = tracker.capture(map, "a", 3.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertTrue(a4.previousTransformAvailable());
        assertTranslation(a4.previousTransform(), 2f, 0f, 0f);

        TemporalMotionState b4 = tracker.capture(map, "b", 0.0, 4.0, 0.0,
                TemporalMotionState.Source.BLOCK_ENTITY, TRANSLATION_ONLY, UNAVAILABLE);
        assertFalse(b4.previousTransformAvailable());
        assertNull(b4.previousTransform());
        assertTranslation(b4.currentTransform(), 0f, 4f, 0f);
    }

    @Test
    void worldEpochChangeAndResetClearPreviousTransforms() throws Exception {
        TemporalMotionTracker tracker = new TemporalMotionTracker();
        WeakHashMap<Object, TemporalMotionTracker.Entry> entities = internalMap(tracker, "entities");
        tracker.beginFrame(1L, 1L);
        TemporalMotionState first = capture(tracker, entities, null, 1.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY);
        assertEquals(1, entities.size());
        assertTranslation(first.currentTransform(), 1f, 0f, 0f);

        tracker.beginFrame(2L, 2L); // World epoch changed: entries are discarded.
        assertTrue(entities.isEmpty());
        TemporalMotionState afterWorldChange = capture(tracker, entities, null, 2.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY);
        assertNull(afterWorldChange.previousTransform());
        assertFalse(afterWorldChange.previousTransformAvailable());
        assertTranslation(afterWorldChange.currentTransform(), 2f, 0f, 0f);

        tracker.beginFrame(3L, 2L);
        TemporalMotionState second = capture(tracker, entities, null, 3.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY);
        assertTrue(second.previousTransformAvailable());
        assertTranslation(second.previousTransform(), 2f, 0f, 0f);

        tracker.reset();
        assertTrue(entities.isEmpty());
        tracker.beginFrame(4L, 9L);
        TemporalMotionState afterReset = capture(tracker, entities, null, 4.0, 0.0, 0.0,
                TemporalMotionState.Source.ENTITY);
        assertNull(afterReset.previousTransform());
        assertFalse(afterReset.previousTransformAvailable());
        assertTranslation(afterReset.currentTransform(), 4f, 0f, 0f);
    }

    @Test
    void stateFactoryKeepsSingleDefensiveCopyPerMatrix() {
        Matrix4f current = new Matrix4f().translation(1f, 2f, 3f);
        Matrix4f previous = new Matrix4f().translation(-1f, -2f, -3f);
        TemporalMotionState state = TemporalMotionState.of(current, previous,
                TemporalMotionState.CoordinateSpace.WORLD, TRANSLATION_ONLY, UNAVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertNotSame(current, state.currentTransform());
        assertNotSame(previous, state.previousTransform());
        assertTrue(state.previousTransformAvailable());
        assertTranslation(state.currentTransform(), 1f, 2f, 3f);
        assertTranslation(state.previousTransform(), -1f, -2f, -3f);

        current.translation(9f, 9f, 9f);
        previous.translation(8f, 8f, 8f);
        assertTranslation(state.currentTransform(), 1f, 2f, 3f);
        assertTranslation(state.previousTransform(), -1f, -2f, -3f);

        TemporalMotionState withoutPrevious = TemporalMotionState.of(current, null,
                TemporalMotionState.CoordinateSpace.WORLD, TRANSLATION_ONLY, UNAVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertNull(withoutPrevious.previousTransform());
        assertFalse(withoutPrevious.previousTransformAvailable());
        assertFalse(withoutPrevious.objectMotionAvailable());

        TemporalMotionState direct = new TemporalMotionState(current, previous, true,
                TemporalMotionState.CoordinateSpace.WORLD, TRANSLATION_ONLY, UNAVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertNotSame(current, direct.currentTransform());
        assertNotSame(previous, direct.previousTransform());
        assertNotSame(direct.currentTransform(), direct.previousTransform());
    }

    @SuppressWarnings("unchecked")
    private static WeakHashMap<Object, TemporalMotionTracker.Entry> internalMap(TemporalMotionTracker tracker,
                                                                               String fieldName) throws Exception {
        Field field = TemporalMotionTracker.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (WeakHashMap<Object, TemporalMotionTracker.Entry>) field.get(tracker);
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void stationaryEntityReusesStateAfterPreviousTransformIsEstablished() {
        var tracker = new TemporalMotionTracker();
        var position = new BlockPos(8, 9, 10);
        var blockEntity = new ChestBlockEntity(position, Blocks.CHEST.defaultBlockState());
        var state = new BlockEntityRenderState();
        state.blockPos = position;

        tracker.beginFrame(20L, 1L);
        var first = tracker.captureBlockEntity(blockEntity, state);
        tracker.beginFrame(21L, 1L);
        var second = tracker.captureBlockEntity(blockEntity, state);
        assertTrue(second.previousTransformAvailable());
        assertNotSame(first, second);
        tracker.beginFrame(22L, 1L);
        var third = tracker.captureBlockEntity(blockEntity, state);
        assertSame(second, third);

        state.blockPos = new BlockPos(9, 9, 10);
        tracker.beginFrame(23L, 1L);
        var moved = tracker.captureBlockEntity(blockEntity, state);
        assertNotSame(second, moved);
        assertEquals(new Matrix4f().translation(9f, 9f, 10f), moved.currentTransform());
        assertEquals(new Matrix4f().translation(8f, 9f, 10f), moved.previousTransform());
        tracker.beginFrame(24L, 1L);
        var settled = tracker.captureBlockEntity(blockEntity, state);
        assertNotSame(moved, settled);
        tracker.beginFrame(25L, 1L);
        assertSame(settled, tracker.captureBlockEntity(blockEntity, state));
    }

    @Test
    void capturesBlockEntityTranslationsAndReusesFrameState() {
        var tracker = new TemporalMotionTracker();
        var position = new BlockPos(1, 2, 3);
        var blockEntity = new ChestBlockEntity(position, Blocks.CHEST.defaultBlockState());
        var state = new BlockEntityRenderState();
        state.blockPos = new BlockPos(4, -5, 6);

        tracker.beginFrame(10L, 3L);
        var first = tracker.captureBlockEntity(blockEntity, state);
        assertEquals(new Matrix4f().translation(4f, -5f, 6f), first.currentTransform());
        assertEquals(TemporalMotionState.Source.BLOCK_ENTITY, first.source());
        assertEquals(TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                first.transformCompleteness());
        assertEquals(TemporalMotionState.DeformationHistory.UNAVAILABLE, first.deformationHistory());
        assertFalse(first.previousTransformAvailable());
        assertNull(first.previousTransform());
        assertSame(first, tracker.captureBlockEntity(blockEntity, state));

        state.blockPos = new BlockPos(9, 9, 9);
        assertSame(first, tracker.captureBlockEntity(blockEntity, state));
        state.blockPos = null;
        assertSame(first, tracker.captureBlockEntity(blockEntity, state));

        tracker.beginFrame(11L, 3L);
        state.blockPos = new BlockPos(7, 8, 9);
        var second = tracker.captureBlockEntity(blockEntity, state);
        assertTrue(second.previousTransformAvailable());
        assertEquals(new Matrix4f().translation(7f, 8f, 9f), second.currentTransform());
        assertEquals(new Matrix4f().translation(4f, -5f, 6f), second.previousTransform());

        tracker.beginFrame(12L, 3L);
        state.blockPos = null;
        var fallback = tracker.captureBlockEntity(blockEntity, state);
        assertTrue(fallback.previousTransformAvailable());
        assertEquals(new Matrix4f().translation(1f, 2f, 3f), fallback.currentTransform());
        assertEquals(new Matrix4f().translation(7f, 8f, 9f), fallback.previousTransform());
        assertEquals(new Matrix4f().translation(7f, 8f, 9f), second.currentTransform());
        assertEquals(new Matrix4f().translation(4f, -5f, 6f), second.previousTransform());
        assertEquals(new Matrix4f().translation(4f, -5f, 6f), first.currentTransform());

        tracker.beginFrame(14L, 3L);
        state.blockPos = new BlockPos(-1, 0, 2);
        var gap = tracker.captureBlockEntity(blockEntity, state);
        assertFalse(gap.previousTransformAvailable());
        assertNull(gap.previousTransform());
        assertEquals(new Matrix4f().translation(-1f, 0f, 2f), gap.currentTransform());

        tracker.beginFrame(15L, 4L);
        var reset = tracker.captureBlockEntity(blockEntity, state);
        assertFalse(reset.previousTransformAvailable());
        assertNull(reset.previousTransform());
        assertEquals(new Matrix4f().translation(-1f, 0f, 2f), reset.currentTransform());
    }
}
