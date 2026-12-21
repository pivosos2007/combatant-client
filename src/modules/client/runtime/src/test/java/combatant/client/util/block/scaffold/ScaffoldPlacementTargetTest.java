/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScaffoldPlacementTargetTest {
    private static final BlockPos SUPPORT = new BlockPos(2, 60, 3);
    private static final Direction FACE = Direction.EAST;
    private static final Vec3 HIT = new Vec3(3.0, 60.5, 3.5);
    private static final ScaffoldPlacementTarget TARGET = new ScaffoldPlacementTarget(
            SUPPORT, SUPPORT.relative(FACE), FACE, HIT, 60.25, null);

    @Test
    void acceptsMatchingFaceAtOrAboveMinimumHeight() {
        assertTrue(TARGET.matches(TARGET.toHitResult()));
        assertTrue(TARGET.matches(new BlockHitResult(new Vec3(3.0, 60.25, 3.5), FACE, SUPPORT, false)));
    }

    @Test
    void rejectsWrongFaceCellHeightAndMiss() {
        assertFalse(TARGET.matches(null));
        assertFalse(TARGET.matches(BlockHitResult.miss(HIT, FACE, SUPPORT)));
        assertFalse(TARGET.matches(new BlockHitResult(HIT, Direction.WEST, SUPPORT, false)));
        assertFalse(TARGET.matches(new BlockHitResult(HIT, FACE, SUPPORT.above(), false)));
        assertFalse(TARGET.matches(new BlockHitResult(new Vec3(3.0, 60.24, 3.5), FACE, SUPPORT, false)));
    }

    @Test
    void rejectsNonFiniteCoordinatesEvenWhenFaceAndCellMatch() {
        assertFalse(TARGET.matches(new BlockHitResult(new Vec3(Double.NaN, 60.5, 3.5), FACE, SUPPORT, false)));
        assertFalse(TARGET.matches(new BlockHitResult(new Vec3(3.0, Double.POSITIVE_INFINITY, 3.5), FACE, SUPPORT, false)));
        assertFalse(TARGET.matches(new BlockHitResult(new Vec3(3.0, 60.5, Double.NEGATIVE_INFINITY), FACE, SUPPORT, false)));
    }

    @Test
    void rejectsUnavailablePlayerBeforeReadingWorld() {
        assertFalse(TARGET.canPlaceAt(null, InteractionHand.MAIN_HAND, null, TARGET.toHitResult()));
    }
}
