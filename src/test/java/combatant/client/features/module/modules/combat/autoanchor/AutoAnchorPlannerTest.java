/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Regression coverage for planner admission and diagnostic boundary contracts. */
class AutoAnchorPlannerTest {
    @Test
    void rejectsNonFiniteAndNegativeDamage() {
        assertFalse(AutoAnchorPlanner.validDamage(Float.NaN));
        assertFalse(AutoAnchorPlanner.validDamage(Float.POSITIVE_INFINITY));
        assertFalse(AutoAnchorPlanner.validDamage(Float.NEGATIVE_INFINITY));
        assertFalse(AutoAnchorPlanner.validDamage(-0.1f));
        assertTrue(AutoAnchorPlanner.validDamage(0.0f));
        assertTrue(AutoAnchorPlanner.validDamage(1.5f));
    }

    @Test
    void rejectsNonFinitePositions() {
        assertFalse(AutoAnchorPlanner.finitePosition(null));
        assertFalse(AutoAnchorPlanner.finitePosition(new Vec3(Double.NaN, 0, 0)));
        assertFalse(AutoAnchorPlanner.finitePosition(new Vec3(0, Double.POSITIVE_INFINITY, 0)));
        assertFalse(AutoAnchorPlanner.finitePosition(new Vec3(0, 0, Double.NEGATIVE_INFINITY)));
        assertTrue(AutoAnchorPlanner.finitePosition(new Vec3(-0.5, 65.5, -12.0)));
    }

    @Test
    void directClickMustAddressIntendedCell() {
        BlockPos target = new BlockPos(-4, 65, -7);
        BlockHitResult direct = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false);
        assertTrue(AutoAnchorPlanner.matchesIntendedCell(target, direct, true));
        assertFalse(AutoAnchorPlanner.matchesIntendedCell(target.above(), direct, true));
        assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, direct, false));
    }

    @Test
    void supportFaceMustPointIntoIntendedCell() {
        BlockPos target = new BlockPos(-4, 65, -7);
        for (Direction side : Direction.values()) {
            BlockPos support = target.relative(side.getOpposite());
            Vec3 hit = Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(0.5));
            BlockHitResult valid = new BlockHitResult(hit, side, support, false);
            BlockHitResult reversed = new BlockHitResult(hit, side.getOpposite(), support, false);
            assertTrue(AutoAnchorPlanner.matchesIntendedCell(target, valid, false), side.name());
            assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, reversed, false), side.name());
            assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, valid, true), side.name());
        }
    }

    @Test
    void rejectsMissAndNonFiniteHit() {
        BlockPos target = new BlockPos(0, 64, 0);
        assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, null, true));
        BlockHitResult miss = BlockHitResult.miss(Vec3.atCenterOf(target), Direction.UP, target);
        assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, miss, true));
        BlockHitResult invalid = new BlockHitResult(new Vec3(Double.NaN, 64, 0), Direction.UP, target, false);
        assertFalse(AutoAnchorPlanner.matchesIntendedCell(target, invalid, true));
    }

    @Test
    void invalidContextPublishesEmptyScanAndEvaluationDoesNotPublishCounters() {
        AutoAnchorPlanner planner = new AutoAnchorPlanner();
        AutoAnchorPlanner.ScanResult empty = planner.scan(null, null, null, 4);
        assertNull(empty.bestPlace());
        assertNull(empty.bestExplode());
        assertEquals(0, empty.scanned());
        assertNull(planner.evaluate(null, BlockPos.ZERO, null));
        assertEquals(empty.scanned(), planner.lastScanned());
        assertEquals(empty.candidates(), planner.lastCandidates());
        assertEquals(empty.safeCandidates(), planner.lastSafeCandidates());
        assertEquals(empty.selfDamageRejects(), planner.lastSelfDamageRejects());
    }
}
