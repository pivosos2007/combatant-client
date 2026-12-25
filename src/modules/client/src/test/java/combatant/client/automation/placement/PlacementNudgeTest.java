/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.placement;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Placement sequencing regression tests for GrimAC's DuplicateRotPlace check. In Grim the block
 * place queued by a USE_ITEM_ON packet is evaluated during the next flying packet, before that
 * packet's rotation update, so it sees the yaw delta of the move packet that delivered the click
 * rotation. The nudge cadence makes every placement-delivering move have a zero or <=2 degree yaw
 * delta, which Grim always rewards without comparing against the previous placement.
 */
final class PlacementNudgeTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void nudgePitchCandidatesAlwaysChangeLookAndStayCloseToTheAim() {
        double[] quanta = {0.0, 0.0096, 0.15, 0.3, 0.5, 0.6144};
        for (double gcd : quanta) {
            List<Float> pitches = PlacementExecutor.candidatePitches(12.0f, 12.0f, gcd);
            assertFalse(pitches.isEmpty(), "no pitch nudge candidate for gcd=" + gcd);
            boolean gridAlignedSeen = false;
            for (float pitch : pitches) {
                assertTrue(Float.isFinite(pitch));
                float change = Math.abs(pitch - 12.0f);
                assertTrue(change >= 0.02f, "pitch must change so vanilla sends a look packet (gcd=" + gcd + ")");
                assertTrue(change <= 2.0f + 1.0e-3f, "pitch nudge too large: " + change);
                if (gcd > 1.0e-3 && isGridAligned(change, gcd)) gridAlignedSeen = true;
            }
            if (gcd > 1.0e-3) {
                assertTrue(gridAlignedSeen, "expected at least one grid-aligned pitch nudge for gcd=" + gcd);
            }
        }
    }

    @Test
    void nudgeYawCandidatesNeverReachDuplicateRotPlaceThreshold() {
        double[] quanta = {0.0, 0.0096, 0.15, 0.3, 0.5, 0.6144};
        for (double gcd : quanta) {
            List<Float> deltas = PlacementExecutor.candidateYawDeltas(10.0f, 36.565f, gcd);
            assertFalse(deltas.isEmpty(), "no yaw nudge candidate for gcd=" + gcd);
            for (float delta : deltas) {
                assertTrue(Float.isFinite(delta));
                assertTrue(Math.abs(delta) >= 0.05f - 1.0e-4f, "zero yaw nudge sends no look packet");
                assertTrue(Math.abs(delta) <= 2.0f, "Grim DuplicateRotPlace compares deltas above 2 degrees");
                assertTrue(Math.abs(delta) <= 1.9f + 1.0e-3f);
                if (gcd > 1.0e-3) {
                    assertTrue(isGridAligned(delta, gcd),
                            "yaw nudge must stay on the mouse quantum grid: " + delta + " gcd=" + gcd);
                }
            }
        }
    }

    @Test
    void duplicateRotPlaceFlagsEqualSymmetricJumpsButNotTheNudgeCadence() {
        // Old one-cell-ahead NORMAL pipeline on symmetric trap cells: consecutive placements are
        // delivered by moves with identical 25 degree yaw deltas.
        List<Float> oldYaws = List.of(0.0f, 25.0f, 50.0f, 75.0f);
        assertTrue(simulateDuplicateRotPlace(oldYaws, new boolean[]{false, true, true, true}) > 0,
                "repeated equal yaw jumps must reproduce the Grim DuplicateRotPlace flag");

        // New cadence: aim move (no click), nudge move (same yaw, small pitch change), click + aim
        // next move, nudge, ... Every placement is evaluated against the preceding nudge move.
        List<Float> nudgeYaws = List.of(0.0f, 0.0f, 25.0f, 25.0f, 50.0f, 50.0f, 75.0f);
        boolean[] clickBeforeMove = {false, false, true, false, true, false, true};
        assertEquals(0, simulateDuplicateRotPlace(nudgeYaws, clickBeforeMove),
                "nudge cadence must never trigger DuplicateRotPlace even with symmetric cell geometry");
    }

    private static boolean isGridAligned(float value, double gcd) {
        double steps = value / gcd;
        return Math.abs(steps - Math.round(steps)) < 5.0E-2;
    }

    /**
     * Mirrors GrimAC's DuplicateRotPlace listener ordering: a queued USE_ITEM_ON is checked when
     * the next flying packet arrives, before that packet's rotation delta is stored.
     *
     * @return number of flags raised across the move packets
     */
    private static int simulateDuplicateRotPlace(List<Float> yaws, boolean[] clickBeforeMove) {
        float lastYaw = 0.0f;
        float deltaX = 0.0f;
        float lastPlacedDeltaX = 0.0f;
        boolean rotated = false;
        int flags = 0;
        for (int i = 0; i < yaws.size(); i++) {
            float yaw = yaws.get(i);
            if (clickBeforeMove[i]) {
                if (rotated) {
                    if (deltaX > 2.0f) {
                        float xDiff = Math.abs(deltaX - lastPlacedDeltaX);
                        if (xDiff < 0.0001f) flags++;
                    }
                    lastPlacedDeltaX = deltaX;
                    rotated = false;
                }
            }
            deltaX = Math.abs(yaw - lastYaw);
            lastYaw = yaw;
            rotated = true;
        }
        return flags;
    }
}
