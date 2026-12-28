/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static combatant.client.features.module.modules.player.offhand.OffhandSwapState.Step.*;
import static org.junit.jupiter.api.Assertions.*;

/** Covers the local offhand swap request lifecycle without Minecraft or network state. */
class OffhandSwapStateTest {
    private static final int CONFIRM = OffhandSwapper.CONFIRM_TICKS;
    private static final int TIMEOUT = OffhandSwapper.TIMEOUT_TICKS;

    @Test
    void awaitingClickWaitsWhileQueuedAndLosesWhenQueueDisappearsOrExpires() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();
        int token = state.begin(player, level, uuid, 100);

        assertTrue(state.pending());
        assertTrue(state.awaitingClick());
        assertTrue(state.matchesContext(player, level, uuid));
        assertTrue(state.owns(token, player, level, uuid));
        assertSame(WAIT, state.update(true, 100, true, false));
        assertSame(WAIT, state.update(true, 100 + TIMEOUT, true, false));
        assertSame(LOST, state.update(true, 100, false, false));
        assertSame(LOST, state.update(true, 100 + TIMEOUT + 1, true, false));
    }

    @Test
    void issuedClickConfirmsOnlyAtConfirmBoundaryWithExpectedOffhandStack() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();
        int token = state.begin(player, level, uuid, 20);
        assertTrue(state.markIssued(token, 21));
        assertFalse(state.awaitingClick());

        assertSame(WAIT, state.update(true, 21 + CONFIRM - 1, false, true));
        assertSame(WAIT, state.update(true, 21 + CONFIRM, false, false));
        assertSame(WAIT, state.update(true, 21 + TIMEOUT, false, false));
        assertSame(TIMED_OUT, state.update(true, 21 + TIMEOUT + 1, false, false));
        assertSame(CONFIRMED, state.update(true, 21 + CONFIRM, false, true));
    }

    @Test
    void contextReplacementCannotShareQueuedPredicateOrConfirmOldClick() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object playerA = new Object();
        Object levelA = new Object();
        UUID uuid = UUID.randomUUID();
        int token = state.begin(playerA, levelA, uuid, 50);
        assertTrue(state.markIssued(token, 50));

        Object playerB = new Object();
        Object levelB = new Object();
        assertFalse(state.matchesContext(playerB, levelA, uuid));
        assertFalse(state.matchesContext(playerA, levelB, uuid));
        assertFalse(state.matchesContext(playerA, levelA, UUID.randomUUID()));
        assertFalse(state.owns(token, playerB, levelA, uuid));
        assertSame(CANCELLED, state.update(false, 50 + CONFIRM, false, true));
    }

    @Test
    void tickRewindCancelsInsteadOfWaitingForAnOldCounter() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();

        int awaiting = state.begin(player, level, uuid, 1000);
        assertSame(CANCELLED, state.update(true, 0, true, false));
        state.reset();

        int issued = state.begin(player, level, uuid, 1000);
        assertTrue(state.markIssued(issued, 1001));
        assertSame(CANCELLED, state.update(true, 999, false, true));
        assertSame(CANCELLED, state.update(true, 1000, false, true));
        assertNotEquals(awaiting, issued);
    }

    @Test
    void resetInvalidatesPreviousTokenAndNextRequestGetsFreshToken() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();

        int first = state.begin(player, level, uuid, 10);
        state.reset();
        assertFalse(state.pending());
        assertFalse(state.awaitingClick());
        assertFalse(state.matchesContext(player, level, uuid));
        assertSame(IDLE, state.update(true, 10, true, true));
        assertFalse(state.markIssued(first, 10));

        int second = state.begin(player, level, uuid, 10);
        assertNotEquals(first, second);
        assertFalse(state.owns(first, player, level, uuid));
        assertFalse(state.markIssued(first, 10));
        assertTrue(state.owns(second, player, level, uuid));
        assertTrue(state.markIssued(second, 10));
        assertFalse(state.markIssued(second, 14));
    }

    @Test
    void malformedConstructionAndOverlappingBeginAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new OffhandSwapState(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> new OffhandSwapState(2, 0));

        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();
        state.begin(player, level, uuid, 1);
        assertThrows(IllegalStateException.class, () -> state.begin(player, level, uuid, 2));
        assertThrows(NullPointerException.class, () -> new OffhandSwapState(CONFIRM, TIMEOUT)
                .begin(null, level, uuid, 1));
    }

    @Test
    void swapClickedAtTickStartCannotConfirmInTheRequestTick() {
        OffhandSwapState state = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();
        int token = state.begin(player, level, uuid, 100);
        assertTrue(state.markIssued(token, 100), "click issued at the pre-move tick start");

        assertSame(WAIT, state.update(true, 100, false, true));
        assertSame(WAIT, state.update(true, 100 + CONFIRM - 1, false, true));
        assertSame(CONFIRMED, state.update(true, 100 + CONFIRM, false, true));
    }

    @Test
    void deadlineArithmeticDoesNotWrapNearIntegerMaximum() {
        OffhandSwapState awaiting = new OffhandSwapState(CONFIRM, TIMEOUT);
        Object player = new Object();
        Object level = new Object();
        UUID uuid = UUID.randomUUID();
        awaiting.begin(player, level, uuid, Integer.MAX_VALUE);
        assertSame(WAIT, awaiting.update(true, Integer.MAX_VALUE, true, false));

        OffhandSwapState issued = new OffhandSwapState(CONFIRM, TIMEOUT);
        int token = issued.begin(player, level, uuid, Integer.MAX_VALUE - 1);
        assertTrue(issued.markIssued(token, Integer.MAX_VALUE));
        assertSame(WAIT, issued.update(true, Integer.MAX_VALUE, false, false));
    }
}
