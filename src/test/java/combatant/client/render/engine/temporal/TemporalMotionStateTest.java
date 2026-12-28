/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.temporal;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TemporalMotionStateTest {
    @Test
    void constructorAndFactoryDefensivelySnapshotMatrices() {
        Matrix4f current = new Matrix4f().translation(1f, 2f, 3f);
        Matrix4f previous = new Matrix4f().translation(-1f, -2f, -3f);
        var expectedCurrent = new Matrix4f(current);
        var expectedPrevious = new Matrix4f(previous);
        var state = new TemporalMotionState(current, previous, true,
                TemporalMotionState.CoordinateSpace.WORLD,
                TemporalMotionState.TransformCompleteness.RIGID,
                TemporalMotionState.DeformationHistory.AVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertNotSame(current, state.currentTransform());
        assertNotSame(previous, state.previousTransform());
        current.translation(9f, 9f, 9f);
        previous.identity();
        assertEquals(expectedCurrent, state.currentTransform());
        assertEquals(expectedPrevious, state.previousTransform());

        Matrix4f sourceCurrent = new Matrix4f().translation(4f, 5f, 6f);
        Matrix4f sourcePrevious = new Matrix4f().translation(7f, 8f, 9f);
        var expectedFactoryCurrent = new Matrix4f(sourceCurrent);
        var expectedFactoryPrevious = new Matrix4f(sourcePrevious);
        var fromFactory = TemporalMotionState.of(sourceCurrent, sourcePrevious,
                TemporalMotionState.CoordinateSpace.WORLD,
                TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                TemporalMotionState.DeformationHistory.UNAVAILABLE,
                TemporalMotionState.Source.BLOCK_ENTITY);
        assertTrue(fromFactory.previousTransformAvailable());
        assertNotSame(sourceCurrent, fromFactory.currentTransform());
        assertNotSame(sourcePrevious, fromFactory.previousTransform());
        sourceCurrent.identity();
        sourcePrevious.identity();
        assertEquals(expectedFactoryCurrent, fromFactory.currentTransform());
        assertEquals(expectedFactoryPrevious, fromFactory.previousTransform());
        assertEquals(TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                fromFactory.transformCompleteness());
        assertEquals(TemporalMotionState.DeformationHistory.UNAVAILABLE,
                fromFactory.deformationHistory());
        assertEquals(TemporalMotionState.Source.BLOCK_ENTITY, fromFactory.source());
    }

    @Test
    void nullMatricesAndDefaultsPreserveMotionContract() {
        var missingPrevious = new TemporalMotionState(new Matrix4f().translation(1f, 2f, 3f),
                null, true, null, null, null, null);
        assertFalse(missingPrevious.previousTransformAvailable());
        assertNull(missingPrevious.previousTransform());
        assertEquals(TemporalMotionState.CoordinateSpace.WORLD, missingPrevious.coordinateSpace());
        assertEquals(TemporalMotionState.TransformCompleteness.FULL, missingPrevious.transformCompleteness());
        assertEquals(TemporalMotionState.DeformationHistory.NOT_REQUIRED, missingPrevious.deformationHistory());
        assertEquals(TemporalMotionState.Source.EXTENSION, missingPrevious.source());
        assertFalse(missingPrevious.objectMotionAvailable());
        assertFalse(missingPrevious.motionAvailable());

        var missingCurrent = TemporalMotionState.of(null, new Matrix4f().translation(1f, 2f, 3f),
                TemporalMotionState.CoordinateSpace.WORLD,
                TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                TemporalMotionState.DeformationHistory.UNAVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertNull(missingCurrent.currentTransform());
        assertTrue(missingCurrent.previousTransformAvailable());
        assertFalse(missingCurrent.objectMotionAvailable());
        assertFalse(missingCurrent.motionAvailable());

        var moving = TemporalMotionState.of(new Matrix4f().translation(3f, 4f, 5f),
                new Matrix4f().translation(1f, 2f, 3f),
                TemporalMotionState.CoordinateSpace.WORLD,
                TemporalMotionState.TransformCompleteness.TRANSLATION_ONLY,
                TemporalMotionState.DeformationHistory.AVAILABLE,
                TemporalMotionState.Source.ENTITY);
        assertTrue(moving.objectMotionAvailable());
        assertTrue(moving.deformationMotionAvailable());
        assertTrue(moving.motionAvailable());
    }
}
