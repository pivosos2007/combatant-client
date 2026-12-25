/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TeleportImpulseTrackerTest {
    private final TeleportImpulseTracker tracker = TeleportImpulseTracker.INSTANCE;

    @BeforeEach
    @AfterEach
    void reset() {
        tracker.resetForTest();
    }

    @Test
    void smallServerCorrectionDoesNotSuppressFollowingPearlTeleport() {
        tracker.applyForTest(Vec3.ZERO, new Vec3(0.5, 0.0, 0.0), 10);
        assertEquals(TeleportImpulseTracker.Kind.CORRECTION, tracker.latest().kind());

        tracker.markPearlForTest(11);
        tracker.applyForTest(new Vec3(0.5, 0.0, 0.0), new Vec3(20.0, 0.0, 0.0), 12);

        assertEquals(TeleportImpulseTracker.Kind.PEARL, tracker.latest().kind());
        assertEquals(12, tracker.latest().tick());
    }

    @Test
    void consecutiveRealTeleportsRemainCorrections() {
        tracker.markPearlForTest(10);
        tracker.applyForTest(Vec3.ZERO, new Vec3(20.0, 0.0, 0.0), 10);
        assertEquals(TeleportImpulseTracker.Kind.PEARL, tracker.latest().kind());

        tracker.applyForTest(new Vec3(20.0, 0.0, 0.0), new Vec3(40.0, 0.0, 0.0), 12);

        assertEquals(TeleportImpulseTracker.Kind.CORRECTION, tracker.latest().kind());
    }

    @Test
    void rollbackAfterRealTeleportIsClassifiedAsCorrection() {
        tracker.markCommandForTest(5);
        tracker.applyForTest(Vec3.ZERO, new Vec3(20.0, 0.0, 0.0), 5);
        assertEquals(TeleportImpulseTracker.Kind.COMMAND, tracker.latest().kind());

        tracker.applyForTest(new Vec3(20.0, 0.0, 0.0), new Vec3(1.0, 0.0, 0.0), 40);

        assertEquals(TeleportImpulseTracker.Kind.CORRECTION, tracker.latest().kind());
    }

    @Test
    void resetClearsPendingTriggerWindowsButKeepsSequenceMonotonic() {
        tracker.applyForTest(Vec3.ZERO, new Vec3(0.5, 0.0, 0.0), 1);
        long before = tracker.latest().sequence();
        tracker.markPearlForTest(10);
        tracker.resetForTest();

        tracker.applyForTest(Vec3.ZERO, new Vec3(20.0, 0.0, 0.0), 12);

        assertEquals(TeleportImpulseTracker.Kind.GENERIC, tracker.latest().kind());
        assertEquals(before + 1, tracker.latest().sequence());
    }

    @Test
    void activePearlTargetSurvivesCorrectionsInsideItsWindow() {
        assertFalse(TeleportImpulseTracker.shouldClearActiveTarget(
                TeleportImpulseTracker.Kind.CORRECTION, 15, 22));
        assertTrue(TeleportImpulseTracker.shouldClearActiveTarget(
                TeleportImpulseTracker.Kind.CORRECTION, 23, 22));
        assertTrue(TeleportImpulseTracker.shouldClearActiveTarget(
                TeleportImpulseTracker.Kind.PEARL, 15, 22));
        assertTrue(TeleportImpulseTracker.shouldClearActiveTarget(
                TeleportImpulseTracker.Kind.CORRECTION, 0, Integer.MIN_VALUE));
    }
}
