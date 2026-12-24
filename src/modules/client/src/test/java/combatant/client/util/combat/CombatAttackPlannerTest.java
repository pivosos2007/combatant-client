/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import combatant.client.util.click.AttackPressing.StrikeReadiness;
import combatant.client.util.player.simulation.PlayerActorState;
import combatant.client.util.player.simulation.PlayerSimulationCache;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CombatAttackPlannerTest {

    @Test
    void lookaheadIsExtendedToTenTicksAndFindsDelayedFallingCrit() {
        assertEquals(10, CombatAttackPlanner.LOOKAHEAD);

        CombatAttackPlanner.Opportunity now = new CombatAttackPlanner.Opportunity(
                StrikeReadiness.FULL, false, true, false);

        // Crit only becomes ready at tick 9 (Jump Boost / upward stair delay > old 7-tick cap)
        CombatAttackPlanner.Plan plan = CombatAttackPlanner.select(
                now,
                true,
                false,
                tick -> new CombatAttackPlanner.Opportunity(
                        StrikeReadiness.FULL,
                        tick >= 9,
                        true,
                        false),
                tick -> StrikeReadiness.FULL);

        assertEquals(9, plan.attackTick());
        assertTrue(plan.critical());
        assertFalse(plan.attackNow());
        assertTrue(plan.hasAttackWithin(10));
        assertFalse(plan.hasAttackWithin(8));
    }

    @Test
    void airborneRangeMarginPreventsPrematureWeakGroundOrAscendingHits() {
        double reach = 3.0;
        double groundMargin = CombatAttackPlanner.effectiveRangeMargin(false);
        double airborneMargin = CombatAttackPlanner.effectiveRangeMargin(true);

        assertTrue(airborneMargin < groundMargin);
        assertEquals(0.15, groundMargin, 1.0E-9);
        assertEquals(0.03, airborneMargin, 1.0E-9);

        // Target at 2.92 blocks: out of conservative ground margin (2.85), still inside active jump reach (2.97)
        double distSq = 2.92 * 2.92;
        assertFalse(CombatAttackPlanner.isWithinReach(distSq, reach, groundMargin));
        assertTrue(CombatAttackPlanner.isWithinReach(distSq, reach, airborneMargin));
    }

    @Test
    void apexSnapshotRequiresAllowApexCritFlagAndClearEnvironment() {
        AABB box = new AABB(-0.3, 65.0, -0.3, 0.3, 66.8, 0.3);
        PlayerActorState.Motion apexMotion = new PlayerActorState.Motion(
                new Vec3(0.0, 65.0, 0.0),
                new Vec3(0.0, -0.02, 0.0),
                box,
                0.0,
                false,
                false,
                false,
                false,
                false,
                0.0,
                0.0,
                false,
                false,
                0,
                PlayerActorState.GroundSupport.AIRBORNE
        );
        PlayerSimulationCache.SimulatedPlayerSnapshot apexSnapshot =
                new PlayerSimulationCache.SimulatedPlayerSnapshot(apexMotion);

        assertFalse(CombatAttackPlanner.isCriticalSnapshot(apexSnapshot));
        assertFalse(CombatAttackPlanner.isCriticalSnapshot(apexSnapshot, false));
        assertTrue(CombatAttackPlanner.isCriticalSnapshot(apexSnapshot, true));

        PlayerActorState.Motion waterApex = new PlayerActorState.Motion(
                new Vec3(0.0, 65.0, 0.0),
                new Vec3(0.0, -0.02, 0.0),
                box,
                0.0,
                false,
                false,
                false,
                true,
                false,
                0.5,
                0.0,
                false,
                false,
                0,
                PlayerActorState.GroundSupport.AIRBORNE
        );
        assertFalse(CombatAttackPlanner.isCriticalSnapshot(
                new PlayerSimulationCache.SimulatedPlayerSnapshot(waterApex), true));
    }

    @Test
    void finisherAndSmashStrikeImmediatelyWithoutWaitingForCrit() {
        CombatAttackPlanner.Opportunity finisherNow = new CombatAttackPlanner.Opportunity(
                StrikeReadiness.FINISHER, false, true, true);
        CombatAttackPlanner.Plan finisherPlan = CombatAttackPlanner.select(
                finisherNow,
                true,
                true,
                tick -> new CombatAttackPlanner.Opportunity(StrikeReadiness.FULL, true, true, false),
                tick -> StrikeReadiness.FULL);
        assertTrue(finisherPlan.attackNow());
        assertEquals(0, finisherPlan.attackTick());
        assertFalse(finisherPlan.startJump());

        CombatAttackPlanner.Opportunity smashNow = new CombatAttackPlanner.Opportunity(
                StrikeReadiness.SMASH, false, true, false);
        CombatAttackPlanner.Plan smashPlan = CombatAttackPlanner.select(
                smashNow,
                true,
                false,
                tick -> new CombatAttackPlanner.Opportunity(StrikeReadiness.FULL, true, true, false),
                tick -> StrikeReadiness.FULL);
        assertTrue(smashPlan.attackNow());
        assertEquals(0, smashPlan.attackTick());
    }
}
