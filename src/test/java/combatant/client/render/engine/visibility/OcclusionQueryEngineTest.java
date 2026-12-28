/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class OcclusionQueryEngineTest {
    @Test
    void clearRayInKnownAirIsClear() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.CLEAR,
                OcclusionQueryEngine.traceRay(world.world(), 0.5, 0.5, 0.5, 20.5, 0.5, 0.5));
    }

    @Test
    void opaqueCellBlocksRayAndOffsetRayRemainsClear() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0)
                .opaque(5, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(world.world(), 0.5, 0.5, 0.5, 10.5, 0.5, 0.5));
        assertEquals(OcclusionQueryEngine.RayOutcome.CLEAR,
                OcclusionQueryEngine.traceRay(world.world(), 0.5, 1.5, 0.5, 10.5, 1.5, 0.5));
    }

    @Test
    void missingMiddleSectionIsUnknown() {
        // Start in section 0, middle section 1 is absent, end section 2 is known empty.
        TestWorld world = new TestWorld().sections(0, 0, 0).sections(2, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(world.world(), 0.5, 0.5, 0.5, 40.5, 0.5, 0.5));
    }

    @Test
    void opaqueCellAfterUnknownSectionStillProvesBlocked() {
        TestWorld world = new TestWorld().sections(0, 0, 0).sections(2, 0, 0)
                .opaque(35, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(world.world(), 0.5, 0.5, 0.5, 40.5, 0.5, 0.5));
    }

    @Test
    void mixedBrickHoleOpensRayWhileFullBrickBlocks() {
        TestWorld full = new TestWorld().sections(0, 0, 0, 3, 0, 0);
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 8; x < 12; x++) full.opaque(x, y, z);
            }
        }
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(full.world(), 0.5, 0.5, 0.5, 20.5, 0.5, 0.5));
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(full.world(), 0.5, 1.5, 0.5, 20.5, 1.5, 0.5));

        TestWorld holed = new TestWorld().sections(0, 0, 0, 3, 0, 0);
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 8; x < 12; x++) {
                    if (y == 0 && z == 0) continue;
                    holed.opaque(x, y, z);
                }
            }
        }
        assertEquals(OcclusionQueryEngine.RayOutcome.CLEAR,
                OcclusionQueryEngine.traceRay(holed.world(), 0.5, 0.5, 0.5, 20.5, 0.5, 0.5));
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(holed.world(), 0.5, 1.5, 0.5, 20.5, 1.5, 0.5));
    }

    @Test
    void unknownBrickInPathFailsOpenUnlessLaterBrickBlocks() {
        TestWorld unknown = new TestWorld().sections(0, 0, 0).sections(2, 0, 0);
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(unknown.world(), 0.5, 0.5, 0.5, 36.5, 0.5, 0.5));
        for (int y = 0; y < 4; y++) {
            for (int z = 0; z < 4; z++) {
                for (int x = 36; x < 40; x++) unknown.opaque(x, y, z);
            }
        }
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(unknown.world(), 0.5, 0.5, 0.5, 40.5, 0.5, 0.5));
    }

    @Test
    void unknownStartOrEndCellFailsOpen() {
        TestWorld world = new TestWorld().sections(0, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(world.world(), 20.5, 0.5, 0.5, 0.5, 0.5, 0.5));
        TestWorld blocked = new TestWorld().sections(0, 0, 0, 1, 0, 0).opaque(5, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(blocked.world(), 0.5, 0.5, 0.5, 5.5, 0.5, 0.5));
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(blocked.world(), 5.5, 0.5, 0.5, 10.5, 0.5, 0.5));
    }

    @Test
    void negativeCoordinatesAreTraversedCorrectly() {
        TestWorld world = new TestWorld().sections(-2, 0, 0, 0, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.CLEAR,
                OcclusionQueryEngine.traceRay(world.world(), -0.5, 0.5, 0.5, -20.5, 0.5, 0.5));
        TestWorld blocked = new TestWorld().sections(-2, 0, 0, 0, 0, 0).opaque(-5, 0, 0).build();
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(blocked.world(), -0.5, 0.5, 0.5, -20.5, 0.5, 0.5));
    }

    @Test
    void fullWallOccludesTargetBox() {
        TestWorld world = wallWorld();
        OcclusionQueryEngine.VisibilityResult result = OcclusionQueryEngine.evaluate(
                world.world(), cell(0.25, 0.25, 0.25), new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8), 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, result);
    }

    @Test
    void targetInOpenAirIsVisible() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0).build();
        OcclusionQueryEngine.VisibilityResult result = OcclusionQueryEngine.evaluate(
                world.world(), cell(0.25, 0.25, 0.25), new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8), 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, result);
    }

    @Test
    void holeInWallKeepsTargetVisible() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0);
        // Wall at x=3 except a three-block-tall window at z=0, y=0..2.
        for (int y = -1; y <= 3; y++) {
            for (int z = -1; z <= 1; z++) {
                if (y >= 0 && y <= 2 && z == 0) continue;
                world.opaque(3, y, z);
            }
        }
        OcclusionQueryEngine.VisibilityResult result = OcclusionQueryEngine.evaluate(
                world.world(), cell(0.25, 0.25, 0.25),
                new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8), 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, result);
    }

    @Test
    void targetBeyondTraceDistanceIsNotOccluded() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 5, 0, 0).build();
        OcclusionQueryEngine.VisibilityResult result = OcclusionQueryEngine.evaluate(
                world.world(), cell(0.25, 0.25, 0.25),
                new AABB(80.0, 0.0, 0.0, 80.6, 1.8, 0.6), 64.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN, result);
    }

    @Test
    void anyCameraCellCornerCanSeeAroundOccluder() {
        // Wall cell (5,0,0) blocks the centre ray, but the camera cell reaches z>=1 where
        // cell (5,0,1) and the cells beyond are transparent.
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0).opaque(5, 0, 0).build();
        AABB cameraCell = new AABB(1.25, 0.25, 0.9, 1.75, 0.75, 1.4);
        AABB target = new AABB(19.0, 0.4, 0.2, 19.2, 0.6, 0.3);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                OcclusionQueryEngine.evaluate(world.world(), cameraCell, target, 128.0));
        // The exact centre ray is blocked, proving the corner sample made the difference.
        assertEquals(OcclusionQueryEngine.RayOutcome.BLOCKED,
                OcclusionQueryEngine.traceRay(world.world(), 1.5, 0.5, 1.15, 19.1, 0.5, 0.25));
        // A degenerate point camera at that centre is still occluded.
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                OcclusionQueryEngine.evaluateFromPoint(
                        world.world(), 1.5, 0.5, 1.15, target, 128.0));
    }

    @Test
    void transparentAndPartialBlocksNeverBlockRays() {
        // Only opaque full cubes are recorded; a section without those bits is transparent.
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0).build();
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                OcclusionQueryEngine.evaluate(world.world(), cell(0.25, 0.25, 0.25),
                        new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8), 128.0));
    }

    @Test
    void invalidInputsFailOpen() {
        TestWorld world = new TestWorld().sections(0, 0, 0).build();
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluate(null, cell(0, 0, 0), new AABB(1, 1, 1, 2, 2, 2), 128));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluate(OcclusionWorld.EMPTY, cell(0, 0, 0), new AABB(1, 1, 1, 2, 2, 2), 128));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluate(world.world(), cell(0, 0, 0),
                        new AABB(Double.NaN, 0, 0, 1, 1, 1), 128));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluate(world.world(), cell(0, 0, 0),
                        new AABB(1, 1, 1, Double.POSITIVE_INFINITY, 2, 2), 128));
        assertEquals(OcclusionQueryEngine.RayOutcome.UNKNOWN,
                OcclusionQueryEngine.traceRay(world.world(), 0, 0, 0, Double.POSITIVE_INFINITY, 0, 0));
    }

    @Test
    void cameraInsideTargetBoundsFailsOpen() {
        TestWorld world = new TestWorld().sections(0, 0, 0).build();
        AABB box = new AABB(0.0, 0.0, 0.0, 2.0, 2.0, 2.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluate(world.world(), cell(0.25, 0.25, 0.25), box, 128.0));
    }

    @Test
    void flatBoxAndThinTargetsUseInteriorSamples() {
        TestWorld world = wallWorld();
        AABB thin = new AABB(4.9, 0.5, 0.5, 4.9, 0.5, 0.5);
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                OcclusionQueryEngine.evaluate(world.world(), cell(0.25, 0.25, 0.25), thin, 128.0));
    }

    @Test
    void pointQueryMatchesDegenerateCellForOccludedVisibleAndInvalidInputs() {
        TestWorld wall = wallWorld();
        AABB blockedTarget = new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8);
        double[][] points = {
                {0.5, 0.5, 0.5},
                {1.5, 0.5, 0.5},
                {3.5, 0.5, 1.5},
                {4.0, 0.5, 0.5},
                {8.5, 0.5, 0.5}
        };
        for (double[] point : points) {
            AABB degenerate = new AABB(point[0], point[1], point[2],
                    point[0], point[1], point[2]);
            assertEquals(OcclusionQueryEngine.evaluate(wall.world(), degenerate, blockedTarget, 128.0),
                    OcclusionQueryEngine.evaluateFromPoint(wall.world(),
                            point[0], point[1], point[2], blockedTarget, 128.0),
                    "point query must match a degenerate camera cell");
        }
        TestWorld open = new TestWorld().sections(0, 0, 0, 1, 0, 0).build();
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                OcclusionQueryEngine.evaluateFromPoint(open.world(), 0.5, 0.5, 0.5, blockedTarget, 128.0));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluateFromPoint(open.world(), Double.NaN, 0.5, 0.5, blockedTarget, 128.0));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluateFromPoint(open.world(), 0.5, 0.5, 0.5, blockedTarget,
                        Double.POSITIVE_INFINITY));
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                OcclusionQueryEngine.evaluateFromPoint(open.world(), 0.5, 0.5, 0.5, null, 128.0));
    }

    @Test
    void partiallyFlatCameraCellsKeepCornerSampling() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0).opaque(5, 0, 0).build();
        AABB target = new AABB(19.0, 0.4, 0.2, 19.2, 0.6, 0.3);
        AABB flatCell = new AABB(1.25, 0.5, 0.9, 1.75, 0.5, 1.4);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                OcclusionQueryEngine.evaluate(world.world(), flatCell, target, 128.0));
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                OcclusionQueryEngine.evaluateFromPoint(world.world(), 1.5, 0.5, 1.15, target, 128.0));
        AABB thinTarget = new AABB(19.1, 0.5, 0.25, 19.1, 0.5, 0.25);
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                OcclusionQueryEngine.evaluate(world.world(), cell(0.25, 0.25, 0.25), thinTarget, 128.0));
    }

    private static TestWorld wallWorld() {
        TestWorld world = new TestWorld().sections(0, 0, 0, 1, 0, 0);
        for (int y = -1; y <= 3; y++) {
            for (int z = -1; z <= 2; z++) world.opaque(3, y, z);
        }
        return world;
    }

    private static AABB cell(double x, double y, double z) {
        return new AABB(x, y, z, x + 0.5, y + 0.5, z + 0.5);
    }

    private static final class TestWorld {
        private final Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<long[]> words = new Long2ObjectOpenHashMap<>();

        TestWorld sections(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    for (int z = minZ; z <= maxZ; z++) {
                        sections.put(OcclusionWorld.sectionKey(x, y, z), OcclusionSection.EMPTY);
                    }
                }
            }
            return this;
        }

        TestWorld sections(int x, int y, int z) {
            return sections(x, y, z, x, y, z);
        }

        TestWorld opaque(int blockX, int blockY, int blockZ) {
            int sx = blockX >> 4, sy = blockY >> 4, sz = blockZ >> 4;
            long key = OcclusionWorld.sectionKey(sx, sy, sz);
            long[] sectionWords = words.get(key);
            if (sectionWords == null) {
                sectionWords = new long[64];
                words.put(key, sectionWords);
            }
            int bit = OcclusionSection.bitIndex(blockX & 15, blockY & 15, blockZ & 15);
            sectionWords[bit >>> 6] |= 1L << (bit & 63);
            sections.put(key, OcclusionSection.EMPTY); // placeholder replaced on build
            return this;
        }

        TestWorld build() {
            return this;
        }

        OcclusionWorld world() {
            Long2ObjectOpenHashMap<OcclusionSection> built = new Long2ObjectOpenHashMap<>();
            built.putAll(sections);
            for (var entry : words.long2ObjectEntrySet()) {
                built.put(entry.getLongKey(), OcclusionSection.of(entry.getValue()));
            }
            return new OcclusionWorld(1L, built);
        }
    }
}
