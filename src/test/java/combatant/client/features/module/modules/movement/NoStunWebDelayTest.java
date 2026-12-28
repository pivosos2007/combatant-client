/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class NoStunWebDelayTest {
    private static final double SWORD_DAMAGE = 0.125;
    private static final BlockPos WEB = new BlockPos(1, 64, 1);

    @Test
    void serverFinishTimingUsesWorstCaseTickBoundary() {
        assertEquals(400.0, NoStunWebPacketDelay.predictedBreakMs(SWORD_DAMAGE));
        assertEquals(1000.0, NoStunWebPacketDelay.predictedBreakMs(0.05));
        assertTrue(Double.isInfinite(NoStunWebPacketDelay.predictedBreakMs(0.0)));

        assertEquals(0.625, NoStunWebPacketDelay.serverProgressAtFinish(SWORD_DAMAGE, 250), 1.0E-9);
        assertEquals(0.75, NoStunWebPacketDelay.serverProgressAtFinish(SWORD_DAMAGE, 300), 1.0E-9);
        assertFalse(NoStunWebPacketDelay.serverAcceptsFinish(SWORD_DAMAGE, 299));
        assertTrue(NoStunWebPacketDelay.serverAcceptsFinish(SWORD_DAMAGE, 300));
        assertFalse(NoStunWebPacketDelay.serverAcceptsFinish(0.1, 300));
        assertTrue(NoStunWebPacketDelay.serverAcceptsFinish(0.1, 350));
        assertFalse(NoStunWebPacketDelay.serverAcceptsFinish(SWORD_DAMAGE, -1));
    }

    @Test
    void fastBreakBalanceMatchesGrimEarlyFinishAndDecayRules() {
        assertEquals(130.0, NoStunWebPacketDelay.fastBreakBalanceAfter(0.0, SWORD_DAMAGE, 300), 1.0E-9);
        assertEquals(30.0, NoStunWebPacketDelay.fastBreakBalanceAfter(0.0, SWORD_DAMAGE, 400), 1.0E-9);
        assertEquals(25.0, NoStunWebPacketDelay.fastBreakBalanceAfter(0.0, SWORD_DAMAGE, 405), 1.0E-9);
        assertEquals(0.0, NoStunWebPacketDelay.fastBreakBalanceAfter(0.0, SWORD_DAMAGE, 406), 1.0E-9);
        assertEquals(27.0, NoStunWebPacketDelay.fastBreakBalanceAfter(30.0, SWORD_DAMAGE, 406), 1.0E-9);
        assertEquals(630.0, NoStunWebPacketDelay.fastBreakBalanceAfter(500.0, SWORD_DAMAGE, 300), 1.0E-9);
        assertFalse(NoStunWebPacketDelay.fastBreakDecayReady(SWORD_DAMAGE, 405));
        assertTrue(NoStunWebPacketDelay.fastBreakDecayReady(SWORD_DAMAGE, 406));
        assertTrue(Double.isInfinite(NoStunWebPacketDelay.fastBreakBalanceAfter(0.0, 0.0, 300)));
    }

    @Test
    void startDelayBalanceCountsRapidRestartsAndDecaysAfterGap() {
        assertEquals(0.0, NoStunWebPacketDelay.delayBalanceAfterStart(0.0, Long.MIN_VALUE, 1_000), 1.0E-9);
        assertEquals(250.0, NoStunWebPacketDelay.delayBalanceAfterStart(0.0, 1_000, 1_050), 1.0E-9);
        assertEquals(90.0, NoStunWebPacketDelay.delayBalanceAfterStart(100.0, 1_000, 1_275), 1.0E-9);
        assertEquals(0.0, NoStunWebPacketDelay.delayBalanceAfterStart(0.0, 1_000, 1_300), 1.0E-9);

        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        delay.noteStart(WEB, Direction.UP, 1_000L, SWORD_DAMAGE, 1);
        assertEquals(0.0, delay.delayBalanceMs(), 1.0E-9);
        assertTrue(delay.noteFinish(WEB, 1_300L, SWORD_DAMAGE, 1, 1));
        assertEquals(1_300L, delay.lastFinishMs());

        assertTrue(delay.canStart(1_350L, 650.0));
        assertFalse(delay.canStart(1_350L, 240.0));
        delay.noteStart(WEB, Direction.UP, 1_350L, SWORD_DAMAGE, 1);
        assertEquals(250.0, delay.delayBalanceMs(), 1.0E-9);
        assertTrue(delay.noteFinish(WEB, 1_650L, SWORD_DAMAGE, 2, 2));

        delay.noteStart(WEB, Direction.UP, 1_700L, SWORD_DAMAGE, 1);
        assertEquals(500.0, delay.delayBalanceMs(), 1.0E-9);
        assertTrue(delay.noteFinish(WEB, 2_000L, SWORD_DAMAGE, 3, 3));

        assertFalse(delay.canStart(2_050L, 650.0));
        assertTrue(delay.canStart(2_275L, 650.0));
        delay.noteStart(WEB, Direction.UP, 2_275L, SWORD_DAMAGE, 1);
        assertEquals(450.0, delay.delayBalanceMs(), 1.0E-9);
    }

    @Test
    void shouldReleaseStopHoldsForTimingAndReleasesOnContactOrFullDuration() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        delay.noteStart(WEB, Direction.UP, 1_000L, SWORD_DAMAGE, 1);

        assertFalse(delay.shouldReleaseStop(true, SWORD_DAMAGE, SWORD_DAMAGE, 299, 650.0));
        assertTrue(delay.shouldReleaseStop(true, SWORD_DAMAGE, SWORD_DAMAGE, 300, 650.0));
        assertFalse(delay.shouldReleaseStop(false, SWORD_DAMAGE, SWORD_DAMAGE, 300, 650.0));
        assertFalse(delay.shouldReleaseStop(false, SWORD_DAMAGE, SWORD_DAMAGE, 405, 650.0));
        assertTrue(delay.shouldReleaseStop(false, SWORD_DAMAGE, SWORD_DAMAGE, 406, 650.0));
        assertTrue(delay.shouldReleaseStop(false, SWORD_DAMAGE, SWORD_DAMAGE, 406, 0.0));

        delay.clearActive();
        delay.noteStart(WEB, Direction.UP, 1_000L, SWORD_DAMAGE, 1);
        assertFalse(delay.shouldReleaseStop(true, SWORD_DAMAGE, SWORD_DAMAGE, 300, 0.0));
    }

    @Test
    void earlyFinishBudgetAccumulatesAndDecayStillReleases() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        long start = 1_000L;
        for (int i = 0; i < 5; i++) {
            assertTrue(delay.canStart(start, 650.0));
            delay.noteStart(WEB, Direction.UP, start, SWORD_DAMAGE, 1);
            assertTrue(delay.shouldReleaseStop(true, SWORD_DAMAGE, SWORD_DAMAGE, 300, 650.0));
            assertTrue(delay.noteFinish(WEB, start + 300, SWORD_DAMAGE, i + 1, i));
            assertEquals(130.0 * (i + 1), delay.breakBalanceMs(), 1.0E-9);
            start += 600;
        }

        assertTrue(delay.canStart(start, 650.0));
        delay.noteStart(WEB, Direction.UP, start, SWORD_DAMAGE, 1);
        assertFalse(delay.shouldReleaseStop(true, SWORD_DAMAGE, SWORD_DAMAGE, 300, 650.0));
        assertTrue(delay.shouldReleaseStop(false, SWORD_DAMAGE, SWORD_DAMAGE, 406, 650.0));
        assertTrue(delay.noteFinish(WEB, start + 406, SWORD_DAMAGE, 6, 6));
        assertEquals(585.0, delay.breakBalanceMs(), 1.0E-9);
    }

    @Test
    void finishTracksPendingClearAndAckSeparatesAcceptedFromRejected() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        assertFalse(delay.noteFinish(WEB, 1_300L, SWORD_DAMAGE, 7, 10));

        delay.noteStart(WEB, Direction.UP, 1_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(WEB, 1_400L, SWORD_DAMAGE, 7, 10));
        assertFalse(delay.hasActiveBreak());
        assertTrue(delay.isPendingClear(WEB));
        assertTrue(delay.acknowledge(6, 11, pos -> false).isEmpty());
        assertTrue(delay.isPendingClear(WEB));
        assertTrue(delay.acknowledge(7, 11, pos -> false).isEmpty());
        assertFalse(delay.isPendingClear(WEB));
        assertFalse(delay.isRejected(WEB, 11));

        BlockPos rejectedWeb = new BlockPos(2, 64, 2);
        delay.noteStart(rejectedWeb, Direction.UP, 2_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(rejectedWeb, 2_400L, SWORD_DAMAGE, 8, 20));
        assertEquals(List.of(rejectedWeb), delay.acknowledge(8, 21, pos -> pos.equals(rejectedWeb)));
        assertFalse(delay.isPendingClear(rejectedWeb));
        assertTrue(delay.isRejected(rejectedWeb, 21));
        assertTrue(delay.isRejected(rejectedWeb, 31));
        assertFalse(delay.isRejected(rejectedWeb, 32));
        delay.prune(32);
        assertFalse(delay.isRejected(rejectedWeb, 32));
    }

    @Test
    void blockUpdatesClearActiveBreakAndRejectedPendingClears() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();

        delay.noteStart(WEB, Direction.UP, 1_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(WEB, 1_400L, SWORD_DAMAGE, 9, 10));
        assertFalse(delay.noteBlockUpdate(WEB, false, 11));
        assertFalse(delay.isPendingClear(WEB));
        assertFalse(delay.isRejected(WEB, 11));

        BlockPos active = new BlockPos(2, 64, 2);
        delay.noteStart(active, Direction.UP, 2_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.hasActiveBreak());
        assertTrue(delay.noteBlockUpdate(active, false, 21));
        assertFalse(delay.hasActiveBreak());

        BlockPos pendingWeb = new BlockPos(3, 64, 3);
        delay.noteStart(pendingWeb, Direction.UP, 3_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(pendingWeb, 3_400L, SWORD_DAMAGE, 10, 30));
        assertFalse(delay.noteBlockUpdate(pendingWeb, true, 31));
        assertTrue(delay.isRejected(pendingWeb, 31));
        assertFalse(delay.isPendingClear(pendingWeb));
    }

    @Test
    void pendingClearExpiresOnlyAfterTheBoundaryTick() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        delay.noteStart(WEB, Direction.UP, 4_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(WEB, 4_400L, SWORD_DAMAGE, 11, 40));
        int expiresAt = 40 + NoStunWebPacketDelay.CLEAR_TIMEOUT_TICKS;
        delay.prune(expiresAt);
        assertTrue(delay.isPendingClear(WEB));
        delay.prune(expiresAt + 1);
        assertFalse(delay.isPendingClear(WEB));
    }

    @Test
    void invalidatePreservesFastBreakHistoryWhileResetClearsIt() {
        NoStunWebPacketDelay delay = new NoStunWebPacketDelay();
        deliverFinishedBreak(delay, WEB, 1_000L, 1, 10);
        assertEquals(130.0, delay.breakBalanceMs(), 1.0E-9);

        BlockPos second = WEB.above();
        deliverFinishedBreak(delay, second, 2_000L, 2, 20);
        assertEquals(260.0, delay.breakBalanceMs(), 1.0E-9);
        assertEquals(2_300L, delay.lastFinishMs());

        delay.invalidateSession();
        assertFalse(delay.hasActiveBreak());
        assertFalse(delay.hasSessionState());
        assertEquals(260.0, delay.breakBalanceMs(), 1.0E-9);
        assertEquals(2_300L, delay.lastFinishMs());

        delay.noteStart(WEB, Direction.UP, 3_000L, SWORD_DAMAGE, 2);
        assertTrue(delay.hasActiveBreak());
        delay.invalidateSession();
        assertFalse(delay.hasActiveBreak());

        delay.reset();
        assertFalse(delay.hasSessionState());
        assertEquals(0.0, delay.breakBalanceMs(), 1.0E-9);
        assertEquals(0.0, delay.delayBalanceMs(), 1.0E-9);
        assertEquals(Long.MIN_VALUE, delay.lastFinishMs());
    }

    private static void deliverFinishedBreak(NoStunWebPacketDelay delay, BlockPos pos, long startMs,
                                             int sequence, int tick) {
        delay.noteStart(pos, Direction.UP, startMs, SWORD_DAMAGE, 2);
        assertTrue(delay.noteFinish(pos, startMs + 300L, SWORD_DAMAGE, sequence, tick));
    }
}
