/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The modeled blast origin is independent of the selected click on a bed pair. */
class AutoBedGeometryTest {
    private static final BlockPos FOOT = new BlockPos(10, 64, 10);
    private static final BlockPos HEAD = FOOT.relative(Direction.EAST);
    private static final BlockHitResult FOOT_HIT = topHit(FOOT);
    private static final BlockHitResult HEAD_HIT = topHit(HEAD);

    private static BlockHitResult topHit(BlockPos pos) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
    }

    @Test
    void nearerFootClickDoesNotMoveBlastOrigin() {
        assertSame(FOOT_HIT, AutoBedPlanner.selectBedHit(new Vec3(9, 66, 10.5), FOOT, HEAD, FOOT_HIT, HEAD_HIT));
        assertEquals(Vec3.atCenterOf(HEAD), AutoBedInteractionUtil.bedExplosionVec(HEAD));
        assertNotEquals(Vec3.atCenterOf(FOOT), AutoBedInteractionUtil.bedExplosionVec(HEAD));
    }

    @Test
    void nearerHeadAndTiePreferHead() {
        assertSame(HEAD_HIT, AutoBedPlanner.selectBedHit(new Vec3(13, 66, 10.5), FOOT, HEAD, FOOT_HIT, HEAD_HIT));
        assertSame(HEAD_HIT, AutoBedPlanner.selectBedHit(new Vec3(11, 66, 10.5), FOOT, HEAD, FOOT_HIT, HEAD_HIT));
    }

    @Test
    void oneValidHalfSufficesForClickSelection() {
        Vec3 eyes = new Vec3(11, 66, 10.5);
        assertSame(FOOT_HIT, AutoBedPlanner.selectBedHit(eyes, FOOT, HEAD, FOOT_HIT, null));
        assertSame(HEAD_HIT, AutoBedPlanner.selectBedHit(eyes, FOOT, HEAD, null, HEAD_HIT));
        assertNull(AutoBedPlanner.selectBedHit(eyes, FOOT, HEAD, null, null));
    }

    @Test
    void rejectsWrongCellAndOutOfCellHit() {
        assertTrue(AutoBedInteractionUtil.validHit(FOOT_HIT, FOOT));
        assertFalse(AutoBedInteractionUtil.validHit(FOOT_HIT, HEAD));
        BlockHitResult outside = new BlockHitResult(new Vec3(10.5, 66, 10.5), Direction.UP, FOOT, false);
        assertFalse(AutoBedInteractionUtil.validHit(outside, FOOT));
        assertNull(AutoBedPlanner.selectBedHit(new Vec3(11, 66, 10.5), FOOT, HEAD, outside, FOOT_HIT));
    }

    @Test
    void rejectsMissAndNonfiniteCoordinates() {
        assertFalse(AutoBedInteractionUtil.validHit(BlockHitResult.miss(Vec3.atCenterOf(FOOT), Direction.UP, FOOT), FOOT));
        assertFalse(AutoBedInteractionUtil.validHit(
                new BlockHitResult(new Vec3(Double.NaN, 64, 10.5), Direction.UP, FOOT, false), FOOT));
        assertNull(AutoBedPlanner.selectBedHit(new Vec3(Double.POSITIVE_INFINITY, 66, 10.5), FOOT, HEAD, FOOT_HIT, HEAD_HIT));
    }

    @Test
    void modeledDamageMustBeFiniteAndNonnegative() {
        assertTrue(AutoBedPlanner.validDamage(0));
        assertTrue(AutoBedPlanner.validDamage(1.5f));
        assertFalse(AutoBedPlanner.validDamage(-0.1f));
        assertFalse(AutoBedPlanner.validDamage(Float.NaN));
        assertFalse(AutoBedPlanner.validDamage(Float.POSITIVE_INFINITY));
        assertFalse(AutoBedPlanner.validDamage(Float.NEGATIVE_INFINITY));
    }
}
