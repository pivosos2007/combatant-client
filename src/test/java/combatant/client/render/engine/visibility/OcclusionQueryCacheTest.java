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

import java.util.ArrayDeque;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class OcclusionQueryCacheTest {
    private static final AABB TARGET = new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8);
    private static final AABB TARGET_OTHER = new AABB(6.7, 0.0, 0.2, 7.3, 1.8, 0.8);

    @Test
    void pendingQueryFailsOpenAndCompletedOcclusionIsCached() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        assertEquals(1, cache.jobsSubmitted());
        assertTrue(cache.isInFlight(1));
        assertEquals(1, queue.size());
        queue.remove().run();

        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, input));
        assertEquals(1, cache.jobsCompleted());
        assertEquals(1, cache.jobsSubmitted());
        assertEquals(0, queue.size());

        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, input));
        assertEquals(2, cache.cacheHits());
        assertEquals(1, cache.jobsSubmitted());
    }

    @Test
    void visibleResultIsCachedWithoutMoreJobs() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = input(world, cell(0.25, 0.25, 0.25),
                new AABB(2.0, 0.4, 0.6, 2.6, 1.0, 1.0), 128.0);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        assertEquals(1, cache.jobsSubmitted());
        assertEquals(2, cache.cacheHits());
    }

    @Test
    void changedBoxDoesNotReuseOccludedResultWhilePending() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput first = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        cache.request(1, first);
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, first));

        OcclusionQueryInput changed = input(world, cell(0.25, 0.25, 0.25),
                TARGET_OTHER, 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, changed));
        assertEquals(2, cache.jobsSubmitted());
        assertEquals(0, cache.staleReuses());
    }

    @Test
    void adjacentCameraCellReusesOccludedResultOnlyWhilePending() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput first = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        cache.request(1, first);
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, first));

        OcclusionQueryInput adjacent = input(world, cell(0.75, 0.25, 0.25), TARGET, 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, adjacent));
        assertEquals(1, cache.staleReuses());
        assertEquals(2, cache.jobsSubmitted());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, adjacent));
        assertEquals(1, cache.staleReuses());
        assertEquals(2, cache.cacheHits());
    }

    @Test
    void farCameraCellAndNewWorldSnapshotFallBackToVisible() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput first = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        cache.request(1, first);
        queue.remove().run();
        cache.request(1, first);

        OcclusionQueryInput farCell = input(world, cell(1.25, 0.25, 0.25), TARGET, 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, farCell));
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, farCell));

        OcclusionWorld rebuilt = new OcclusionWorld(world.generation() + 1, copySections(world));
        OcclusionQueryInput newWorld = input(rebuilt, cell(1.25, 0.25, 0.25), TARGET, 128.0);
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, newWorld));
        assertEquals(0, cache.staleReuses());
    }

    @Test
    void oneInFlightJobPerTargetAndNewInputIsSubmittedAfterCompletion() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput first = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        OcclusionQueryInput second = input(world, cell(1.25, 0.25, 0.25), TARGET, 128.0);

        cache.request(7, first);
        cache.request(7, first);
        assertEquals(1, cache.jobsSubmitted());
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(7, second));
        assertEquals(1, cache.jobsSubmitted());
        assertTrue(cache.isInFlight(7));
        assertFalse(queue.isEmpty());

        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(7, second));
        assertEquals(2, cache.jobsSubmitted());
        assertEquals(1, cache.jobsCompleted());
        assertTrue(cache.isInFlight(7));
    }

    @Test
    void rejectedSubmissionIsCountedAndRetried() {
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> false);
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        assertEquals(1, cache.jobsRejected());
        assertEquals(0, cache.jobsSubmitted());
        assertFalse(cache.isInFlight(1));
        cache.request(1, input);
        assertEquals(2, cache.jobsRejected());
    }

    @Test
    void clearDropsBookkeepingAndIgnoresLateCompletion() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        cache.request(1, input);
        cache.clear();
        assertEquals(0, cache.size());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE, cache.request(1, input));
        assertEquals(2, cache.jobsSubmitted());
        assertEquals(1, queue.size());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED, cache.request(1, input));
    }

    @Test
    void maxEntriesClearsMapInsteadOfGrowingWithoutBound() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        }, 2);
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = input(world, cell(0.25, 0.25, 0.25), TARGET, 128.0);
        cache.request(1, input);
        cache.request(2, input);
        assertEquals(2, cache.size());
        cache.request(3, input);
        assertEquals(1, cache.size());
        assertFalse(cache.isInFlight(1));
        assertFalse(cache.isInFlight(2));
        assertTrue(cache.isInFlight(3));
    }

    @Test
    void fieldRequestMatchesInputContractAndReusesValueEqualBounds() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        AABB cell = cell(0.25, 0.25, 0.25);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                cache.request(1, world, cell, TARGET, 128.0));
        assertEquals(1, cache.jobsSubmitted());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.request(1, world, cell(0.25, 0.25, 0.25),
                        new AABB(TARGET.minX, TARGET.minY, TARGET.minZ,
                                TARGET.maxX, TARGET.maxY, TARGET.maxZ), 128.0));
        assertEquals(1, cache.cacheHits());
        assertEquals(1, cache.jobsSubmitted());

        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.request(1, world, cell, TARGET, 64.0));
        assertEquals(2, cache.jobsSubmitted());
        assertEquals(1, cache.cacheHits());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.request(1, world, cell, TARGET, 64.0));
        assertEquals(2, cache.cacheHits());

        OcclusionWorld rebuilt = new OcclusionWorld(world.generation() + 1, copySections(world));
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                cache.request(1, rebuilt, cell, TARGET, 64.0));
        assertEquals(3, cache.jobsSubmitted());
        assertEquals(OcclusionQueryEngine.VisibilityResult.UNKNOWN,
                cache.request(null, world, cell, TARGET, 128.0));
        assertThrows(IllegalArgumentException.class, () -> cache.request(1, null, cell, TARGET, 128.0));
        assertThrows(IllegalArgumentException.class, () -> cache.request(1, world, null, TARGET, 128.0));
        assertThrows(IllegalArgumentException.class, () -> cache.request(1, world, cell, null, 128.0));
    }

    @Test
    void primitiveLongKeyRequestsUseSharedCacheLifecycleAndBound() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<String> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        }, 2);
        OcclusionWorld world = walledWorld();
        AABB cell = cell(0.25, 0.25, 0.25);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                cache.requestLong(9001L, world, cell, TARGET, 128.0));
        assertTrue(cache.isInFlightLong(9001L));
        assertEquals(1, cache.size());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.requestLong(9001L, world, cell(0.25, 0.25, 0.25), TARGET, 128.0));
        assertEquals(1, cache.cacheHits());
        assertEquals(1, cache.size());

        cache.requestLong(9002L, world, cell, TARGET_OTHER, 128.0);
        assertEquals(2, cache.size());
        cache.requestLong(9003L, world, cell, TARGET_OTHER, 128.0);
        assertEquals(1, cache.size());
        assertFalse(cache.isInFlightLong(9001L));
        assertTrue(cache.isInFlightLong(9003L));

        cache.clear();
        assertEquals(0, cache.size());
        assertFalse(cache.isInFlightLong(9003L));
        assertThrows(IllegalArgumentException.class, () -> cache.requestLong(1L, null, cell, TARGET, 128.0));
        assertThrows(IllegalArgumentException.class, () -> cache.requestLong(1L, world, null, TARGET, 128.0));
        assertThrows(IllegalArgumentException.class, () -> cache.requestLong(1L, world, cell, null, 128.0));
    }

    @Test
    void completedTargetStateIsReusedAsNextSubmissionTask() {
        Queue<Runnable> queue = new ArrayDeque<>();
        OcclusionQueryCache<Integer> cache = new OcclusionQueryCache<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        AABB cell = cell(0.25, 0.25, 0.25);

        cache.request(1, world, cell, TARGET, 128.0);
        Runnable firstTask = queue.remove();
        firstTask.run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.request(1, world, cell, TARGET, 128.0));

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                cache.request(1, world, cell, TARGET_OTHER, 128.0));
        assertTrue(queue.size() == 1);
        Runnable secondTask = queue.remove();
        assertSame(firstTask, secondTask);
        secondTask.run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                cache.request(1, world, cell, TARGET_OTHER, 128.0));
        assertEquals(2, cache.jobsSubmitted());
        assertEquals(2, cache.jobsCompleted());
    }

    private static OcclusionQueryInput input(OcclusionWorld world, AABB cell, AABB box, double maxDistance) {
        return new OcclusionQueryInput(world, cell, box, maxDistance);
    }

    private static AABB cell(double x, double y, double z) {
        return new AABB(x, y, z, x + 0.5, y + 0.5, z + 0.5);
    }

    private static OcclusionWorld walledWorld() {
        Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>();
        for (int sx = 0; sx <= 1; sx++) {
            for (int sy = 0; sy <= 1; sy++) {
                for (int sz = 0; sz <= 1; sz++) {
                    sections.put(OcclusionWorld.sectionKey(sx, sy, sz), OcclusionSection.EMPTY);
                }
            }
        }
        long[] words = new long[64];
        for (int y = 0; y <= 3; y++) {
            for (int z = 0; z <= 2; z++) {
                int x = 3;
                int bit = OcclusionSection.bitIndex(x & 15, y & 15, z & 15);
                words[bit >>> 6] |= 1L << (bit & 63);
            }
        }
        // All wall cells in front of the target live in section (0, 0, 0).
        sections.put(OcclusionWorld.sectionKey(0, 0, 0), OcclusionSection.of(words));
        return new OcclusionWorld(1L, sections);
    }

    private static Long2ObjectOpenHashMap<OcclusionSection> copySections(OcclusionWorld world) {
        Long2ObjectOpenHashMap<OcclusionSection> copy = new Long2ObjectOpenHashMap<>();
        for (int sx = 0; sx <= 1; sx++) {
            for (int sy = 0; sy <= 1; sy++) {
                for (int sz = 0; sz <= 1; sz++) {
                    OcclusionSection section = world.section(sx, sy, sz);
                    if (section != null) copy.put(OcclusionWorld.sectionKey(sx, sy, sz), section);
                }
            }
        }
        return copy;
    }
}
