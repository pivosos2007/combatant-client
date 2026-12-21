/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import org.junit.jupiter.api.Test;

import static combatant.client.features.module.modules.combat.autoanchor.AutoAnchorPhase.*;
import static org.junit.jupiter.api.Assertions.*;

/** Tests local observation transitions independently of world access, inventory and server acknowledgement. */
class AutoAnchorPhaseTest {
    @Test
    void activePlacementDoesNotExpire() {
        assertSame(PLACING, PLACING.observe(false, 0, Long.MAX_VALUE));
    }

    @Test
    void placementWaitExpiresAtExactDeadline() {
        assertSame(WAITING_FOR_ANCHOR, WAITING_FOR_ANCHOR.observe(false, 0, 2499));
        assertNull(WAITING_FOR_ANCHOR.observe(false, 0, 2500));
    }

    @Test
    void observedAnchorTakesPrecedenceOverPlacementTimeout() {
        for (AutoAnchorPhase phase : new AutoAnchorPhase[]{PLACING, WAITING_FOR_ANCHOR}) {
            assertSame(CHARGING, phase.observe(true, 0, 2500));
            assertSame(DETONATING, phase.observe(true, 4, 2500));
        }
    }

    @Test
    void activeAnchorPhasesFollowObservedCharges() {
        for (AutoAnchorPhase phase : new AutoAnchorPhase[]{CHARGING, DETONATING}) {
            assertSame(CHARGING, phase.observe(true, 0, 0));
            assertSame(DETONATING, phase.observe(true, 1, 0));
        }
    }

    @Test
    void chargeWaitRetriesOnlyAtDeadlineUnlessChargeAppears() {
        assertSame(WAITING_FOR_CHARGE, WAITING_FOR_CHARGE.observe(true, 0, 749));
        assertSame(CHARGING, WAITING_FOR_CHARGE.observe(true, 0, 750));
        assertSame(DETONATING, WAITING_FOR_CHARGE.observe(true, 1, 0));
        assertSame(DETONATING, WAITING_FOR_CHARGE.observe(true, 4, 750));
    }

    @Test
    void detonationWaitDoesNotTreatChargeLossAsDisappearance() {
        assertSame(WAITING_FOR_DETONATION, WAITING_FOR_DETONATION.observe(true, 0, 749));
        assertSame(WAITING_FOR_DETONATION, WAITING_FOR_DETONATION.observe(true, 4, 749));
        assertSame(CHARGING, WAITING_FOR_DETONATION.observe(true, 0, 750));
        assertSame(DETONATING, WAITING_FOR_DETONATION.observe(true, 1, 750));
    }

    @Test
    void disappearanceReleasesAllExistingAnchorPhases() {
        for (AutoAnchorPhase phase : new AutoAnchorPhase[]{CHARGING, WAITING_FOR_CHARGE,
                DETONATING, WAITING_FOR_DETONATION}) {
            assertNull(phase.observe(false, 0, 0));
            assertNull(phase.observe(false, 0, 750));
        }
    }

    @Test
    void phaseOwnershipAndWaitingAreIndependent() {
        for (AutoAnchorPhase phase : AutoAnchorPhase.values()) {
            assertEquals(phase == PLACING || phase == WAITING_FOR_ANCHOR, phase.isPlacement());
            assertEquals(phase == WAITING_FOR_ANCHOR || phase == WAITING_FOR_CHARGE
                    || phase == WAITING_FOR_DETONATION, phase.isWaiting());
        }
    }
}
