/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.temporal;

import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TemporalMotionTrackerTest {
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
