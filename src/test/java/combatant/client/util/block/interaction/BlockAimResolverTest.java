/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.interaction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlockAimResolverTest {

    private static final BlockPos POS = new BlockPos(4, 64, -7);

    @Test
    void surfaceFaceMapsEveryDirection() {
        for (Direction direction : Direction.values()) {
            assertEquals(MiningSurfaceSamples.Face.valueOf(direction.name()),
                    BlockAimResolver.surfaceFace(direction), direction.name());
        }
    }

    @Test
    void faceFilterRejectsHiddenFacesFromOutsideTheBlock() {
        Vec3 above = new Vec3(POS.getX() + 0.5, POS.getY() + 2.0, POS.getZ() + 0.5);
        assertTrue(BlockAimResolver.isFaceVisibleForAim(above, POS, Direction.UP));
        for (Direction face : new Direction[]{Direction.DOWN, Direction.NORTH, Direction.SOUTH,
                Direction.EAST, Direction.WEST}) {
            assertFalse(BlockAimResolver.isFaceVisibleForAim(above, POS, face), face.name());
        }

        Vec3 eastAndAbove = new Vec3(POS.getX() + 1.2, POS.getY() + 1.4, POS.getZ() + 0.5);
        assertTrue(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.UP));
        assertTrue(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.EAST));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.WEST));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.NORTH));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.SOUTH));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastAndAbove, POS, Direction.DOWN));
    }

    @Test
    void faceFilterKeepsEveryFaceWhenEyesAreInsideTheBlock() {
        Vec3 inside = new Vec3(POS.getX() + 0.5, POS.getY() + 0.5, POS.getZ() + 0.5);
        assertTrue(BlockAimResolver.isEyeInsideCube(inside, POS));
        for (Direction face : Direction.values()) {
            assertTrue(BlockAimResolver.isFaceVisibleForAim(inside, POS, face), face.name());
        }
    }

    @Test
    void onPlaneBoundaryIsNotInsideAndOnlyTheTouchedFaceIsVisible() {
        Vec3 eastPlane = new Vec3(POS.getX() + 1.0, POS.getY() + 0.5, POS.getZ() + 0.5);
        assertFalse(BlockAimResolver.isEyeInsideCube(eastPlane, POS));
        assertTrue(BlockAimResolver.isFaceVisibleForAim(eastPlane, POS, Direction.EAST));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastPlane, POS, Direction.WEST));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastPlane, POS, Direction.UP));
        assertFalse(BlockAimResolver.isFaceVisibleForAim(eastPlane, POS, Direction.DOWN));
    }
}
