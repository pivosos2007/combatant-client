/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HotbarItemMotionTest {
    private static final Object ITEM = new Object();

    private static HotbarItemMotion start(int slot) {
        var motion = new HotbarItemMotion();
        motion.advance(slot, ITEM, false, false, 0f, 0f, true);
        return motion;
    }

    @Test
    void selectedAndNeighbourLift() {
        var motion = start(4);
        assertEquals(4f, motion.lift(4), 1e-5f);
        assertTrue(motion.lift(3) > 0f);
        assertEquals(0f, motion.lift(2), 1e-5f);
        assertEquals(-motion.tilt(3, 1f), motion.tilt(5, 1f), 1e-5f);
    }

    @Test
    void rapidRetargetPreservesTrack() {
        var motion = start(0);
        motion.advance(8, ITEM, false, false, 0f, 0.016f, true);
        float before = motion.visualSlot();
        assertTrue(before > 0f && before < 8f);
        motion.advance(2, ITEM, false, false, 0f, 0f, true);
        assertEquals(before, motion.visualSlot(), 1e-5f);
        for (int i = 0; i < 120; i++) motion.advance(2, ITEM, false, false, 0f, 1f / 120f, true);
        assertEquals(2f, motion.visualSlot(), 1e-5f);
    }

    @Test
    void useAndSwingProduceOppositeInitialResponses() {
        var use = start(4);
        use.advance(4, ITEM, true, false, 0f, 0.02f, true);
        assertTrue(use.lift(4) > 4f);
        var attack = start(4);
        attack.advance(4, ITEM, false, true, 0f, 0.02f, true);
        assertTrue(attack.lift(4) < 4f);
        for (int i = 0; i < 60; i++) attack.advance(4, ITEM, false, false, 0f, 1f / 60f, true);
        assertEquals(4f, attack.lift(4), 1e-5f);
    }

    @Test
    void actionResponseCanBeDisabledAndResetIsImmediate() {
        var motion = start(4);
        motion.advance(4, new Object(), true, true, 0f, 0.02f, false);
        assertEquals(4f, motion.lift(4), 1e-5f);
        motion.reset();
        motion.advance(8, ITEM, false, false, 0f, 0f, true);
        assertEquals(8f, motion.visualSlot(), 1e-5f);
    }

    @Test
    void fixedTimeAcrossFrameRates() {
        var slow = start(0);
        var fast = start(0);
        for (int i = 0; i < 6; i++) slow.advance(8, ITEM, false, false, 0f, 1f / 60f, true);
        for (int i = 0; i < 12; i++) fast.advance(8, ITEM, false, false, 0f, 1f / 120f, true);
        assertEquals(slow.visualSlot(), fast.visualSlot(), 0.001f);
    }
}
