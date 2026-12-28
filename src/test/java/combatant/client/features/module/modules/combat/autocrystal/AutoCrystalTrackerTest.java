/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Regression coverage for the tracker's time arithmetic and spawn-to-support mapping. */
class AutoCrystalTrackerTest {
    @Test
    void inactivityExpiresAtInclusiveBoundary() {
        AutoCrystalAttempt attempt = new AutoCrystalAttempt(null, 100, 1, Vec3.ZERO);
        assertFalse(attempt.isExpiredAt(149, 50));
        assertTrue(attempt.isExpiredAt(150, 50));
        assertTrue(attempt.isExpiredAt(151, 50));
    }

    @Test
    void incrementRefreshesTimestampWithoutMutatingOriginal() {
        AutoCrystalAttempt original = new AutoCrystalAttempt(null, 100, 1, Vec3.ZERO);
        AutoCrystalAttempt next = original.incremented(null, 130);
        assertTrue(original.isExpiredAt(150, 50));
        assertFalse(next.isExpiredAt(150, 50));
        assertTrue(next.isExpiredAt(180, 50));
        assertFalse(original.canSetBlocked(50));
        assertTrue(next.canSetBlocked(50));
    }

    @Test
    void elapsedTimeSurvivesSignedNanoTimeWrap() {
        AutoCrystalAttempt attempt = new AutoCrystalAttempt(null, Long.MAX_VALUE - 4, 1, Vec3.ZERO);
        assertFalse(attempt.isExpiredAt(Long.MIN_VALUE + 3, 10));
        assertTrue(attempt.isExpiredAt(Long.MIN_VALUE + 5, 10));
    }

    @Test
    void attemptCountSaturatesInsteadOfWrapping() {
        AutoCrystalAttempt attempt = new AutoCrystalAttempt(null, 100, Integer.MAX_VALUE, Vec3.ZERO);
        assertTrue(attempt.incremented(null, 101).canSetBlocked(Integer.MAX_VALUE));
    }

    @Test
    void latencyWindowsUseLongArithmeticAndMinimums() {
        assertEquals(TimeUnit.MILLISECONDS.toNanos(50), AutoCrystalTracker.deadLifetimeNanos(-1));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(600), AutoCrystalTracker.deadLifetimeNanos(300));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(1000), AutoCrystalTracker.attemptIdleNanos(10));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(1200), AutoCrystalTracker.attemptIdleNanos(300));
        assertEquals(TimeUnit.MILLISECONDS.toNanos(4L * Integer.MAX_VALUE),
                AutoCrystalTracker.attemptIdleNanos(Integer.MAX_VALUE));
    }

    @Test
    void spawnOriginMapsToSupportIncludingNegativeCoordinates() {
        BlockPos positive = new BlockPos(5, 63, 10);
        BlockPos negative = new BlockPos(-5, -12, -10);
        assertEquals(positive, AutoCrystalTracker.matchingSupport(new Vec3(5.5, 64.0, 10.5)));
        assertEquals(negative, AutoCrystalTracker.matchingSupport(new Vec3(-4.5, -11.0, -9.5)));
    }

    @Test
    void boundaryObservationCannotClearBothAdjacentCells() {
        assertEquals(new BlockPos(6, 63, 10),
                AutoCrystalTracker.matchingSupport(new Vec3(6.0, 64.0, 10.5)));
        assertNull(AutoCrystalTracker.matchingSupport(new Vec3(6.0, 64.0, 11.0)));
        assertNull(AutoCrystalTracker.matchingSupport(new Vec3(Double.NaN, 64.0, 11.0)));
    }

    @Test
    void nullAndDisconnectedClientStatesDoNotThrow() {
        AutoCrystalTracker tracker = new AutoCrystalTracker();
        BlockPos pos = new BlockPos(0, 64, 0);
        tracker.tick(null);
        tracker.onCrystalAttack(null, null);
        tracker.addAwaitingPosition(null, null, pos);
        tracker.markNearbyCrystalsDead(null, null);
        assertFalse(tracker.isAwaitingPositionBlocked(null, pos));
        assertFalse(tracker.isCrystalBlocked(null, 1));
        assertFalse(tracker.isDeadCrystal(1));
        assertFalse(tracker.isPositionBlockedByCrystal(null, pos));
        tracker.removeAwaitingPosition(null);
        tracker.removeAwaitingPositionsNear(null);
    }
}
