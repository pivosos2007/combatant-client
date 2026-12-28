/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Owns one independent {@link OcclusionQueryCache} per visibility view. The primary view has
 * a permanent cache; secondary views are bounded with LRU eviction so shadow, reflection,
 * probe and debug views never evict or contaminate the primary camera results.
 *
 * <p>The set is render-owner-thread affinity: map access and eviction are synchronous, while
 * individual cache workers communicate through their volatile pending slots.</p>
 */
public final class VisibilityViewCacheSet<K> {
    private static final int DEFAULT_MAX_SECONDARY_VIEWS = 15;
    private static final int DEFAULT_MAX_TARGETS_PER_VIEW = 16_384;

    private final VisibilityViewKey primaryView;
    private final int maxSecondaryViews;
    private final int maxTargetsPerView;
    private final OcclusionQueryCache.JobDispatcher dispatcher;
    private final OcclusionQueryCache<K> primaryCache;
    private final LinkedHashMap<VisibilityViewKey, OcclusionQueryCache<K>> secondaryViews;

    public VisibilityViewCacheSet(OcclusionQueryCache.JobDispatcher dispatcher) {
        this(dispatcher, VisibilityViewKey.PRIMARY, DEFAULT_MAX_SECONDARY_VIEWS, DEFAULT_MAX_TARGETS_PER_VIEW);
    }

    public VisibilityViewCacheSet(OcclusionQueryCache.JobDispatcher dispatcher,
                                  VisibilityViewKey primaryView,
                                  int maxSecondaryViews,
                                  int maxTargetsPerView) {
        if (dispatcher == null) throw new IllegalArgumentException("job dispatcher is required");
        if (primaryView == null) throw new IllegalArgumentException("primary view is required");
        if (maxSecondaryViews < 1) throw new IllegalArgumentException("secondary view limit must be positive");
        if (maxTargetsPerView < 1) throw new IllegalArgumentException("target limit must be positive");
        this.dispatcher = dispatcher;
        this.primaryView = primaryView;
        this.maxSecondaryViews = maxSecondaryViews;
        this.maxTargetsPerView = maxTargetsPerView;
        this.primaryCache = new OcclusionQueryCache<>(dispatcher, maxTargetsPerView);
        this.secondaryViews = new LinkedHashMap<>(maxSecondaryViews + 1, 0.75f, true);
    }

    public VisibilityViewKey primaryView() {
        return primaryView;
    }

    public OcclusionQueryCache<K> cache(VisibilityViewKey view) {
        if (view == null) throw new IllegalArgumentException("visibility view is required");
        if (view.equals(primaryView)) return primaryCache;
        OcclusionQueryCache<K> existing = secondaryViews.get(view);
        if (existing != null) return existing;
        if (secondaryViews.size() >= maxSecondaryViews) {
            Iterator<Map.Entry<VisibilityViewKey, OcclusionQueryCache<K>>> iterator =
                    secondaryViews.entrySet().iterator();
            if (iterator.hasNext()) {
                iterator.next().getValue().clear();
                iterator.remove();
            }
        }
        OcclusionQueryCache<K> created = new OcclusionQueryCache<>(dispatcher, maxTargetsPerView);
        secondaryViews.put(view, created);
        return created;
    }

    public boolean isCached(VisibilityViewKey view) {
        if (view == null) return false;
        return view.equals(primaryView) || secondaryViews.containsKey(view);
    }

    public int activeViewCount() {
        return 1 + secondaryViews.size();
    }

    public int secondaryViewCount() {
        return secondaryViews.size();
    }

    /** Clears every cached view and its bookkeeping; subsequent calls recreate caches lazily. */
    public void clear() {
        primaryCache.clear();
        for (OcclusionQueryCache<K> cache : secondaryViews.values()) cache.clear();
        secondaryViews.clear();
    }

    public long jobsSubmitted() { return sum(OcclusionQueryCache::jobsSubmitted); }
    public long jobsCompleted() { return sum(OcclusionQueryCache::jobsCompleted); }
    public long jobsRejected() { return sum(OcclusionQueryCache::jobsRejected); }
    public long cacheHits() { return sum(OcclusionQueryCache::cacheHits); }
    public long staleReuses() { return sum(OcclusionQueryCache::staleReuses); }

    private long sum(ToLongFunctionView<K> metric) {
        long total = metric.apply(primaryCache);
        for (OcclusionQueryCache<K> cache : secondaryViews.values()) total += metric.apply(cache);
        return total;
    }

    @FunctionalInterface
    private interface ToLongFunctionView<K> {
        long apply(OcclusionQueryCache<K> cache);
    }
}
