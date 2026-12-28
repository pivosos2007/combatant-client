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
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisibilityViewCacheSetTest {
    private static final AABB CELL = new AABB(0.25, 0.25, 0.25, 0.75, 0.75, 0.75);
    private static final AABB TARGET = new AABB(4.7, 0.0, 0.2, 5.3, 1.8, 0.8);

    @Test
    void primaryAndSecondaryViewsKeepIndependentQueryCaches() {
        Queue<Runnable> queue = new ArrayDeque<>();
        VisibilityViewCacheSet<Integer> set = new VisibilityViewCacheSet<>(task -> {
            queue.add(task);
            return true;
        });
        OcclusionWorld world = walledWorld();
        OcclusionQueryInput input = new OcclusionQueryInput(world, CELL, TARGET, 128.0);

        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                set.cache(VisibilityViewKey.PRIMARY).request(1, input));
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                set.cache(VisibilityViewKey.PRIMARY).request(1, input));

        VisibilityViewKey shadow = VisibilityViewKey.of("shadow");
        assertEquals(OcclusionQueryEngine.VisibilityResult.VISIBLE,
                set.cache(shadow).request(1, input));
        assertEquals(1, queue.size());
        queue.remove().run();
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                set.cache(shadow).request(1, input));

        assertTrue(set.isCached(VisibilityViewKey.PRIMARY));
        assertTrue(set.isCached(shadow));
        assertFalse(set.cache(VisibilityViewKey.PRIMARY) == set.cache(shadow));
        assertEquals(2, set.jobsSubmitted());
        assertEquals(2, set.cacheHits());
        assertEquals(2, set.activeViewCount());
    }

    @Test
    void secondaryViewsAreBoundedWithLruEvictionAndPrimaryIsPermanent() {
        Queue<Runnable> queue = new ArrayDeque<>();
        VisibilityViewCacheSet<Integer> set = new VisibilityViewCacheSet<>(task -> {
            queue.add(task);
            return true;
        }, VisibilityViewKey.PRIMARY, 2, 16);
        OcclusionQueryInput input = new OcclusionQueryInput(walledWorld(), CELL, TARGET, 128.0);
        VisibilityViewKey shadow = VisibilityViewKey.of("shadow");
        VisibilityViewKey reflection = VisibilityViewKey.of("reflection");
        VisibilityViewKey probe = VisibilityViewKey.of("probe");

        set.cache(VisibilityViewKey.PRIMARY).request(7, input);
        set.cache(shadow).request(1, input);
        set.cache(reflection).request(1, input);
        assertTrue(set.isCached(shadow));
        set.cache(shadow); // touch shadow so reflection becomes least recently used
        set.cache(probe);
        assertTrue(set.isCached(probe));
        assertFalse(set.isCached(reflection));
        assertTrue(set.isCached(shadow));
        assertTrue(set.isCached(VisibilityViewKey.PRIMARY));
        assertEquals(3, set.activeViewCount());
        assertEquals(2, set.secondaryViewCount());
        assertEquals(1, set.cache(VisibilityViewKey.PRIMARY).size());
    }

    @Test
    void clearDropsEveryViewAndMetricsAggregateAcrossViews() {
        VisibilityViewCacheSet<Integer> set = new VisibilityViewCacheSet<>(task -> {
            task.run();
            return true;
        }, VisibilityViewKey.PRIMARY, 4, 16);
        OcclusionQueryInput input = new OcclusionQueryInput(walledWorld(), CELL, TARGET, 128.0);
        set.cache(VisibilityViewKey.PRIMARY).request(1, input);
        set.cache(VisibilityViewKey.of("debug")).request(1, input);

        long beforeClearSubmitted = set.jobsSubmitted();
        assertEquals(2, beforeClearSubmitted);
        assertEquals(2, set.activeViewCount());

        set.clear();
        assertEquals(1, set.activeViewCount());
        assertEquals(0, set.secondaryViewCount());
        assertFalse(set.isCached(VisibilityViewKey.of("debug")));
        assertEquals(0, set.cache(VisibilityViewKey.PRIMARY).size());

        set.cache(VisibilityViewKey.PRIMARY).request(1, input);
        assertEquals(2, set.jobsSubmitted());
        assertEquals(OcclusionQueryEngine.VisibilityResult.OCCLUDED,
                set.cache(VisibilityViewKey.PRIMARY).request(1, input));
    }

    @Test
    void invalidViewKeysAreRejected() {
        VisibilityViewCacheSet<Integer> set = new VisibilityViewCacheSet<>(task -> true);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> VisibilityViewKey.of("  "));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> VisibilityViewKey.of(null));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> set.cache(null));
        assertEquals(VisibilityViewKey.PRIMARY, VisibilityViewKey.of(" primary "));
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
                int bit = OcclusionSection.bitIndex(3, y, z);
                words[bit >>> 6] |= 1L << (bit & 63);
            }
        }
        sections.put(OcclusionWorld.sectionKey(0, 0, 0), OcclusionSection.of(words));
        return new OcclusionWorld(1L, sections);
    }
}
