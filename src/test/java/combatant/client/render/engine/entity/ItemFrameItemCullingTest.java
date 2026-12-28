/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.SharedConstants;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    void contextPushAndPopAreReusableAndNested() {
        assertNull(ItemFrameItemCulling.current());
        ItemFrameItemCulling.push(false, true, NEAR_CAMERA, 0, 0, 0);
        assertSame(ItemFrameItemCulling.current(), ItemFrameItemCulling.current());
        assertTrue(ItemFrameItemCulling.current().backOccluded());
        ItemFrameItemCulling.push(true, false, new Vec3(0, 0, 6), 1, 2, 3);
        assertEquals(1.0, ItemFrameItemCulling.current().frameX());
        assertEquals(3.0, ItemFrameItemCulling.current().frameZ());
        assertFalse(ItemFrameItemCulling.current().backOccluded());
        ItemFrameItemCulling.pop();
        assertEquals(0.0, ItemFrameItemCulling.current().frameX());
        assertTrue(ItemFrameItemCulling.current().backOccluded());
        ItemFrameItemCulling.pop();
        ItemFrameItemCulling.pop();
        assertNull(ItemFrameItemCulling.current());

        try (var ignored = ItemFrameItemCulling.enter(new ItemFrameItemCulling.Context(
                true, false, NEAR_CAMERA, 2, 3, 4))) {
            assertTrue(ItemFrameItemCulling.current().frameInvisible());
            assertEquals(2.0, ItemFrameItemCulling.current().frameX());
        }
        assertNull(ItemFrameItemCulling.current());
    }

    @Test
    void unknownContextOrTransformKeepsAllFaces() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, null, false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(null, visibleContext(false), false, identity));
        assertTrue(ItemFrameItemCulling.shouldKeepQuad(Direction.SOUTH, visibleContext(false),
                false, transform(0, 45, 0, 0, 0, 0, 1, 1, 1)));
    }

    @Test
    void filterQuadsCullsExcludedFaceFromSolidOnlyList() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        BakedQuad north = quad(Direction.NORTH);
        BakedQuad south = quad(Direction.SOUTH);
        BakedQuad east = quad(Direction.EAST);
        List<BakedQuad> original = List.of(north, south, east);
        ItemQuads solidOnly = new ItemQuads(original, original, List.of());

        ItemQuads filtered = ItemFrameItemCulling.filterQuads(solidOnly, false, identity, visibleContext(false));
        assertEquals(List.of(north, east), filtered.all());
        assertSame(filtered.all(), filtered.solid());
        assertTrue(filtered.translucent().isEmpty());

        ItemQuads alreadyCulled = new ItemQuads(List.of(north, east), List.of(north, east), List.of());
        assertSame(alreadyCulled, ItemFrameItemCulling.filterQuads(
                alreadyCulled, false, identity, visibleContext(false)));
        assertSame(solidOnly, ItemFrameItemCulling.filterQuads(
                solidOnly, false, identity, hiddenContext(false)));
        assertSame(solidOnly, ItemFrameItemCulling.filterQuads(
                solidOnly, true, identity, new ItemFrameItemCulling.Context(
                        false, true, new Vec3(0, 0, 2.5), 0, 0, 0)));
        ItemQuads farBlockItem = ItemFrameItemCulling.filterQuads(
                solidOnly, true, identity, new ItemFrameItemCulling.Context(
                        false, true, new Vec3(0, 0, 4.0), 0, 0, 0));
        assertEquals(List.of(north, east), farBlockItem.all());

        List<BakedQuad> onlySouth = List.of(quad(Direction.SOUTH));
        ItemQuads allCulled = ItemFrameItemCulling.filterQuads(
                new ItemQuads(onlySouth, onlySouth, List.of()), false, identity, visibleContext(false));
        assertTrue(allCulled.isEmpty());
        assertTrue(allCulled.solid().isEmpty());
        assertTrue(allCulled.translucent().isEmpty());
    }

    @Test
    void filterQuadsCullsMixedAndTranslucentOnlyLists() {
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        BakedQuad north = quad(Direction.NORTH);
        BakedQuad solidSouth = quad(Direction.SOUTH);
        BakedQuad east = quad(Direction.EAST);
        BakedQuad west = quad(Direction.WEST);
        BakedQuad translucentSouth = quad(Direction.SOUTH);
        ItemQuads mixed = new ItemQuads(
                List.of(north, solidSouth, east, west, translucentSouth),
                List.of(north, solidSouth),
                List.of(east, west, translucentSouth));

        ItemQuads filtered = ItemFrameItemCulling.filterQuads(mixed, false, identity, visibleContext(false));
        assertEquals(List.of(north, east, west), filtered.all());
        assertEquals(List.of(north), filtered.solid());
        assertEquals(List.of(east, west), filtered.translucent());

        List<BakedQuad> translucentOnly = List.of(north, solidSouth, east);
        ItemQuads translucentQuads = new ItemQuads(translucentOnly, List.of(), translucentOnly);
        ItemQuads filteredTranslucent = ItemFrameItemCulling.filterQuads(
                translucentQuads, false, identity, visibleContext(false));
        assertEquals(List.of(north, east), filteredTranslucent.all());
        assertTrue(filteredTranslucent.solid().isEmpty());
        assertSame(filteredTranslucent.all(), filteredTranslucent.translucent());
    }

    @Test
    void filterQuadsPrecomputesRotationAndKeepsPreviousResults() {
        BakedQuad north = quad(Direction.NORTH);
        BakedQuad south = quad(Direction.SOUTH);
        BakedQuad east = quad(Direction.EAST);
        BakedQuad west = quad(Direction.WEST);
        List<BakedQuad> original = List.of(north, south, east, west);
        ItemQuads quads = new ItemQuads(original, original, List.of());
        ItemTransform identity = transform(0, 0, 0, 0, 0, 0, 1, 1, 1);
        ItemTransform rotated = transform(0, 90, 0, 0, 0, 0, 1, 1, 1);

        ItemQuads first = ItemFrameItemCulling.filterQuads(quads, false, identity, visibleContext(false));
        assertEquals(List.of(north, east, west), first.all());

        Direction rotatedExcluded = ItemFrameItemCulling.excludedFace(rotated);
        ItemQuads second = ItemFrameItemCulling.filterQuads(quads, false, rotated, visibleContext(false));
        assertEquals(3, second.all().size());
        for (BakedQuad quad : second.all()) {
            assertFalse(quad.direction() == rotatedExcluded);
        }
        assertEquals(List.of(north, east, west), first.all());
        assertSame(quads, ItemFrameItemCulling.filterQuads(quads, false, null, visibleContext(false)));
        assertSame(quads, ItemFrameItemCulling.filterQuads(quads, false, identity, null));
        assertSame(ItemQuads.EMPTY, ItemFrameItemCulling.filterQuads(
                ItemQuads.EMPTY, false, identity, visibleContext(false)));
        assertNull(ItemFrameItemCulling.filterQuads(null, false, identity, visibleContext(false)));
    }

    private static BakedQuad quad(Direction direction) {
        return new BakedQuad(null, null, null, null, 0L, 0L, 0L, 0L, direction, null);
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
