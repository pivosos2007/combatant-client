/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.time;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimerTest {
    @Test
    void rejectsUnrepresentableOffsetsWithoutResettingReference() {
        Timer timer = new Timer();
        timer.setMs(-60_000L);
        long limit = Long.MAX_VALUE / 1_000_000L;
        assertThrows(ArithmeticException.class, () -> timer.setMs(limit + 1));
        assertThrows(ArithmeticException.class, () -> timer.setMs(-limit - 1));
        assertThrows(ArithmeticException.class, () -> timer.setMs(Long.MAX_VALUE));
        assertThrows(ArithmeticException.class, () -> timer.setMs(Long.MIN_VALUE));
        assertFalse(timer.passedMs(0));
    }

    @Test
    void acceptsBothRepresentableOffsetBoundaries() {
        Timer timer = new Timer();
        long limit = Long.MAX_VALUE / 1_000_000L;
        assertDoesNotThrow(() -> timer.setMs(limit));
        assertDoesNotThrow(() -> timer.setMs(-limit));
    }

    @Test
    void intervalResetDiscardsElapsedTimeOnlyOnSuccess() {
        Timer timer = new Timer();
        timer.setMs(-60_000L);
        assertFalse(timer.every(0));
        assertFalse(timer.passedMs(0));
        timer.setMs(120_000L);
        assertTrue(timer.passedS(60));
        assertTrue(timer.every(60_000L));
        assertFalse(timer.passedMs(60_000L));
        assertFalse(timer.every(60_000L));
    }

    @Test
    void conversionTruncatesSignedSubMillisecondDurationsTowardZero() {
        Timer timer = new Timer();
        assertEquals(0L, timer.getMs(999_999L));
        assertEquals(0L, timer.getMs(-999_999L));
        assertEquals(1L, timer.getMs(1_999_999L));
        assertEquals(-1L, timer.getMs(-1_999_999L));
        assertEquals(Long.MIN_VALUE / 1_000_000L, timer.getMs(Long.MIN_VALUE));
    }
}
