/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.SharedConstants;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ItemFrameItemCullingTest {
    private static final Vec3 NEAR_CAMERA = new Vec3(0.0, 0.0, 3.0);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void wallBehindFrameMustBeFullOccluder() {
        assertTrue(ItemFrameItemCulling.isBackOccluded(Blocks.STONE.defaultBlockState(), Direction.NORTH));
        assertFalse(ItemFrameItemCulling.isBackOccluded(Blocks.AIR.defaultBlockState(), Direction.NORTH));
        assertFalse(ItemFrameItemCulling.isBackOccluded(Blocks.GLASS.defaultBlockState(), Direction.NORTH));
        assertFalse(ItemFrameItemCulling.isBackOccluded(Blocks.STONE_SLAB.defaultBlockState(), Direction.NORTH));
        assertFalse(ItemFrameItemCulling.isBackOccluded(Blocks.STONE.defaultBlockState(), Direction.UP));
        assertFalse(ItemFrameItemCulling.isBackOccluded(null, Direction.NORTH));
    }

    @Test
    void transformGuardAllowsOnlySmallAxisAlignedTransforms() {
        assertTrue(ItemFrameItemCulling.canCullTransformation(transform(0, 0, 0, 0, 0, 0, 1, 1, 1)));
        assertTrue(ItemFrameItemCulling.canCullTransformation(transform(0, 90, 0, 0, 0, 0, -1, 1, 1)));
        assertFalse(ItemFrameItemCulling.canCullTransformation(transform(0, 45, 0, 0, 0, 0, 1, 1, 1)));
        assertFalse(ItemFrameItemCulling.canCullTransformation(transform(0, 0, 1, 0, 0, 0, 1, 1, 1)));
        assertFalse(ItemFrameItemCulling.canCullTransformation(transform(0, 0, 0, 0, 0, 0, 1.1f, 1, 1)));
        assertFalse(ItemFrameItemCulling.canCullTransformation(null));
    }

    @Test
    void excludedFaceFollowsTransformRotationAndMirroring() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        assertEquals(Direction.SOUTH, ItemFrameItemCulling.excludedFace(identity));
        assertFalse(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, visibleContext(false),
                false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.NORTH, visibleContext(false),
                false, identity));

        ItemTransform rotated = transform(0, 90, 0, 0, 0, 0, 1, 1, 1);
        assertEquals(Direction.NORTH.getCounterClockWise(), ItemFrameItemCulling.excludedFace(rotated));

        ItemTransform mirrored = transform(0, 0, 0, 0, 0, 0, -1, 1, 1);
        assertEquals(Direction.NORTH, ItemFrameItemCulling.excludedFace(mirrored));
        assertNull(ItemFrameItemCulling.excludedFace(null));
    }

    @Test
    void visibleFrameAllowsFlatItemCullButInvisibleFrameNeedsWall() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        assertFalse(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, visibleContext(false),
                false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, hiddenContext(false),
                false, identity));
        assertFalse(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, hiddenContext(true),
                false, identity));
    }

    @Test
    void nearbyBlockItemsKeepAllFaces() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        var near = new ItemFrameItemCulling.Context(false, true, new Vec3(0, 0, 2.5), 0, 0, 0);
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, near, true, identity));

        var far = new ItemFrameItemCulling.Context(false, true, new Vec3(0, 0, 4.0), 0, 0, 0);
        assertFalse(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, far, true, identity));
        var farNoWall = new ItemFrameItemCulling.Context(false, false, new Vec3(0, 0, 4.0), 0, 0, 0);
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, farNoWall, true, identity));
    }

    @Test
    void unknownContextOrTransformKeepsAllFaces() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, null, false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(null, visibleContext(false), false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, visibleContext(false),
                false, transform(0, 45, 0, 0, 0, 0, 1, 1, 1)));
    }

    private static ItemFrameItemCulling.Context visibleContext(boolean wall) {
        return new ItemFrameItemCulling.Context(false, wall, NEAR_CAMERA, 0, 0, 0);
    }

    private static ItemFrameItemCulling.Context hiddenContext(boolean wall) {
        return new ItemFrameItemCulling.Context(true, wall, NEAR_CAMERA, 0, 0, 0);
    }

    private static ItemTransform transform(float rx, float ry, float rz,
                                           float tx, float ty, float tz,
                                           float sx, float sy, float sz) {
        return new ItemTransform(
                new Vector3f(rx, ry, rz),
                new Vector3f(tx, ty, tz),
                new Vector3f(sx, sy, sz)
        );
    }
}
