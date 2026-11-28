/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class VanillaChatMotionTest {
    @Test void messageMotionFollowsLineHeightAndTime() {
        VanillaChatMotion motion = new VanillaChatMotion();
        motion.synchronize(new Object());
        assertEquals(0f, motion.messageOffset(1000, 10, false));
        motion.arrived(1000);
        assertEquals(8f, motion.messageOffset(1000, 10, false));
        assertEquals(4f, motion.messageOffset(1075, 10, false));
        float previous = 8f;
        for (long t = 1000; t <= 1200; t++) {
            float offset = motion.messageOffset(t, 10, false);
            assertTrue(offset >= 0f && offset <= previous);
            previous = offset;
        }
        assertEquals(0f, previous);
        assertEquals(0f, motion.messageOffset(1001, 10, true));
        assertEquals(0f, motion.messageOffset(999, 10, false));
        motion.arrived(1200);
        assertEquals(16f, motion.messageOffset(1200, 20, false));
    }

    @Test void disconnectAndClearDoNotReplayHistory() {
        VanillaChatMotion motion = new VanillaChatMotion();
        motion.synchronize(new Object());
        motion.arrived(100);
        assertTrue(motion.messageOffset(101, 10, false) > 0f);
        motion.synchronize(new Object());
        assertEquals(0f, motion.messageOffset(101, 10, false));
        motion.arrived(101);
        motion.clear();
        assertEquals(0f, motion.messageOffset(101, 10, false));
    }

    @Test void inputSlideReturnsToVanillaPosition() {
        assertEquals(8, VanillaChatMotion.inputOffset(0));
        boolean overshoot = false;
        for (long t = 0; t <= 200; t++) {
            int offset = VanillaChatMotion.inputOffset(t);
            assertTrue(offset >= -1 && offset <= 8);
            overshoot |= offset < 0;
        }
        assertTrue(overshoot);
        assertEquals(0, VanillaChatMotion.inputOffset(170));
        assertEquals(0, VanillaChatMotion.inputOffset(250));
    }
}
