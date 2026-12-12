/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiScrollKineticsTest {
    private static final UiScrollKinetics.Physics PHYSICS = UiScrollKinetics.Physics.DEFAULT;
    private static final long MS = 1_000_000L;

    private static UiScrollKinetics moving() {
        var k = new UiScrollKinetics(PHYSICS, 100, 100, 0, 0, 0);
        assertTrue(k.pan(0, -20, 1000, 1000, 20 * MS));
        return k;
    }

    @Test void incrementalPanReversesImmediatelyAtEdgeAndDisablesAxis() {
        var k = new UiScrollKinetics(PHYSICS, 10, 10, 0, 0, 0);
        assertTrue(k.pan(-100, -100, 0, 50, 20 * MS));
        assertEquals(0f, k.x());
        assertEquals(50f, k.y());
        assertTrue(k.pan(-100, -99, 0, 50, 30 * MS));
        assertEquals(49f, k.y());
    }

    @Test void exponentialStepAgreesAcrossFrameSubdivision() {
        var one = moving(); var two = moving();
        assertTrue(one.release(1000, 1000, 20 * MS, false));
        assertTrue(two.release(1000, 1000, 20 * MS, false));
        assertTrue(one.step(1000, 1000, 60 * MS));
        assertTrue(two.step(1000, 1000, 40 * MS));
        assertTrue(two.step(1000, 1000, 60 * MS));
        assertEquals(one.y(), two.y(), .0001f);
        assertTrue(one.y() > 120);
        assertEquals(100f, one.x());
    }

    @Test void staleReleaseReducedMotionAndUnsampledPressDoNotFling() {
        assertFalse(moving().release(1000, 1000, 150 * MS, false));
        assertFalse(moving().release(1000, 1000, 20 * MS, true));
        var k = new UiScrollKinetics(PHYSICS, 0, 0, 0, 0, 0);
        assertTrue(k.pan(0, -20, 1000, 1000, MS));
        assertFalse(k.release(1000, 1000, MS, false));
    }

    @Test void frameStallIsCappedAndSuspendStopsMotion() {
        var one = moving(); var two = moving();
        assertTrue(one.release(1000, 1000, 20 * MS, false));
        assertTrue(two.release(1000, 1000, 20 * MS, false));
        assertTrue(one.step(1000, 1000, 120 * MS));
        assertTrue(two.step(1000, 1000, 70 * MS));
        assertEquals(one.y(), two.y(), .0001f);
        float stopped = one.y();
        assertFalse(one.step(1000, 1000, 400 * MS));
        assertFalse(one.flinging());
        assertEquals(stopped, one.y());
    }

    @Test void flingClampsToCurrentExtentAndStopsAtEdge() {
        var k = moving();
        assertTrue(k.release(1000, 1000, 20 * MS, false));
        assertTrue(k.step(1000, 125, 40 * MS));
        assertEquals(125f, k.y());
        assertFalse(k.flinging());
        assertFalse(k.step(1000, 1000, 60 * MS));
    }

    @Test void invalidGeometryAndTimeCannotPoisonState() {
        var k = moving();
        assertFalse(k.pan(Float.NaN, 0, 1000, 1000, 30 * MS));
        assertFalse(k.pan(0, 0, 1000, 1000, 10 * MS));
        assertEquals(120f, k.y());
        assertThrows(IllegalArgumentException.class, () -> new UiScrollKinetics.Physics(0, 1, 1, MS, MS));
    }

    @Test void anchorCorrectionDoesNotEnterVelocitySample() {
        var baseline = moving(); var rebased = moving();
        assertTrue(rebased.rebase(100, 320, 1000, 1000));
        assertTrue(baseline.pan(0, -40, 1000, 1000, 40 * MS));
        assertTrue(rebased.pan(0, -40, 1000, 1000, 40 * MS));
        assertEquals(200f, rebased.y() - baseline.y());
        assertTrue(baseline.release(1000, 1000, 40 * MS, false));
        assertTrue(rebased.release(1000, 1000, 40 * MS, false));
        assertTrue(baseline.step(1000, 1000, 60 * MS));
        assertTrue(rebased.step(1000, 1000, 60 * MS));
        assertEquals(200f, rebased.y() - baseline.y(), .0001f);
    }

    @Test void stationaryAnchorCorrectionDoesNotCreateFling() {
        var k = new UiScrollKinetics(PHYSICS, 0, 100, 0, 0, 0);
        assertTrue(k.rebase(0, 200, 0, 1000));
        assertTrue(k.pan(0, 0, 0, 1000, 20 * MS));
        assertFalse(k.release(0, 1000, 20 * MS, false));
        assertEquals(200f, k.y());
    }

    @Test void shrinkingAxisClampsWithoutReversingMomentum() {
        var k = moving();
        assertTrue(k.release(1000, 1000, 20 * MS, false));
        assertTrue(k.rebase(100, 110, 1000, 110));
        assertTrue(k.step(1000, 110, 40 * MS));
        assertEquals(110f, k.y());
        assertFalse(k.flinging());
    }

}
