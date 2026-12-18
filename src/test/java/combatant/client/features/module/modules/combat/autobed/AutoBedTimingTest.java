/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import org.junit.jupiter.api.Test;

import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.*;
import static combatant.client.features.module.modules.combat.autobed.AutoBedTiming.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

/** Tests clock and local observation boundaries without Minecraft or network state. */
class AutoBedTimingTest {
    @Test
    void unsetTimestampIsImmediatelyEligibleEvenAtClockOrigin() {
        assertEquals(Long.MAX_VALUE, elapsedMs(0, UNSET_MS));
        assertEquals(0, remainingMs(0, UNSET_MS, 1000));
    }

    @Test
    void zeroIsARealActionTimestamp() {
        assertEquals(1000, remainingMs(0, 0, 1000));
        assertEquals(1, remainingMs(999, 0, 1000));
        assertEquals(0, remainingMs(1000, 0, 1000));
    }

    @Test
    void futurePublicationAndDisabledDelayNeverProduceNegativeAgeOrWait() {
        assertEquals(0, elapsedMs(10, 11));
        assertEquals(100, remainingMs(10, 11, 100));
        assertEquals(0, remainingMs(10, 11, -1));
    }

    @Test
    void placementObservationCannotAdoptAtOrAfterDeadline() {
        for (boolean present : new boolean[]{true, false}) {
            assertSame(WAITING_FOR_PLACEMENT, WAITING_FOR_PLACEMENT.advance(present, 179));
            assertSame(NONE, WAITING_FOR_PLACEMENT.advance(present, 180));
            assertSame(NONE, WAITING_FOR_PLACEMENT.advance(present, 1000));
        }
    }

    @Test
    void placementNeedsAValidatedObservationBeforeItCanExplode() {
        assertFalse(WAITING_FOR_PLACEMENT.canExplode());
        assertSame(FIRST_EXPLOSION, WAITING_FOR_PLACEMENT.acceptObservation());
        assertTrue(FIRST_EXPLOSION.canExplode());
        assertSame(NONE, NONE.acceptObservation());
    }

    @Test
    void firstAdmissionSpendsInstantBypassRegardlessOfResult() {
        assertFalse(FIRST_EXPLOSION.bypassesExplosionDelay(false));
        assertTrue(FIRST_EXPLOSION.bypassesExplosionDelay(true));
        var after = FIRST_EXPLOSION.afterExplosionAdmission();
        assertSame(READY, after);
        assertFalse(after.bypassesExplosionDelay(true));
        assertSame(READY, after.afterExplosionAdmission());
        assertEquals(499, remainingMs(101, 100, 500));
    }

    @Test
    void alreadyObservedBedDisappearingReleasesReservationImmediately() {
        assertSame(NONE, FIRST_EXPLOSION.advance(false, 0));
        assertSame(NONE, READY.advance(false, 0));
        assertSame(NONE, WAITING_FOR_EXPLOSION.advance(false, 0));
    }

    @Test
    void explosionWaitRetriesOnlyAtDeadlineAndNeverRestoresInstantBypass() {
        assertSame(WAITING_FOR_EXPLOSION, WAITING_FOR_EXPLOSION.advance(true, 319));
        assertFalse(WAITING_FOR_EXPLOSION.canExplode());
        var retry = WAITING_FOR_EXPLOSION.advance(true, 320);
        assertSame(READY, retry);
        assertFalse(retry.bypassesExplosionDelay(true));
        assertEquals(180, remainingMs(420, 100, 500));
        assertSame(NONE, WAITING_FOR_EXPLOSION.advance(false, 320));
    }

    @Test
    void readyPairDoesNotExpireOnItsOwnWhileStillPresent() {
        assertSame(READY, READY.advance(true, Long.MAX_VALUE));
        assertSame(FIRST_EXPLOSION, FIRST_EXPLOSION.advance(true, Long.MAX_VALUE));
        assertFalse(READY.isWaiting());
        assertTrue(WAITING_FOR_PLACEMENT.isWaiting());
        assertTrue(WAITING_FOR_EXPLOSION.isWaiting());
    }
}
