/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;

import java.util.Objects;
import java.util.WeakHashMap;

/**
 * World-owned pull subscriptions for block-content changes. No world, section or consumer
 * callbacks are retained here. The owner thread alone may subscribe, retarget, poll and close.
 * Changes are coalesced by spatial key, bounded by the subscribed region rather than a history.
 * An initial reconcile requires reading the relevant sections through WorldBlockQueries
 * (which binds their revision notifications). Keys are invalidation hints, not block payloads.
 * A consumer must resolve the current revision/availability when processing a key.
 */
public final class WorldSectionChanges {
    private final Thread owner = Thread.currentThread();
    private final long worldEpoch;
    private final WeakHashMap<Subscription, Boolean> subscriptions = new WeakHashMap<>();

    WorldSectionChanges(long worldEpoch) { this.worldEpoch = worldEpoch; }

    Subscription subscribe(ChunkRegion region, int minY, int maxY) {
        requireOwner();
        var result = new Subscription(region, minY, maxY);
        subscriptions.put(result, Boolean.TRUE);
        return result;
    }

    void sectionChanged(long key) {
        requireOwner();
        if (subscriptions.isEmpty()) return;
        for (var subscription : subscriptions.keySet()) {
            subscription.invalidateSection(key);
        }
    }

    void columnChanged(int x, int z) {
        requireOwner();
        if (subscriptions.isEmpty()) return;
        for (var subscription : subscriptions.keySet()) {
            if (!subscription.reconcile && subscription.containsColumn(x, z)) {
                subscription.columns.add(SectionPos.asLong(x, 0, z));
            }
        }
    }

    void windowChanged() {
        requireOwner();
        if (subscriptions.isEmpty()) return;
        for (var subscription : subscriptions.keySet()) subscription.requestReconcile();
    }

    private void requireOwner() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("Section subscription outside world owner thread");
        }
    }

    /** Caller-owned key arrays. Column keys use SectionPos encoding with y = 0. */
    public record Changes(long worldEpoch, boolean reconcile, long[] sections, long[] columns) { }

    public final class Subscription implements AutoCloseable {
        private ChunkRegion region;
        private int minY, maxY;
        private final LongOpenHashSet sections = new LongOpenHashSet();
        private final LongOpenHashSet columns = new LongOpenHashSet();
        private boolean reconcile = true;
        private boolean closed;

        private Subscription(ChunkRegion region, int minY, int maxY) {
            setRegion(region, minY, maxY);
        }

        /** Changing interest requires a new membership reconciliation, not a replay of old deltas. */
        public void retarget(ChunkRegion region, int minY, int maxY) {
            checkOpen();
            if (this.region.equals(region) && this.minY == minY && this.maxY == maxY) return;
            setRegion(region, minY, maxY);
            requestReconcile();
        }

        private void setRegion(ChunkRegion region, int minY, int maxY) {
            Objects.requireNonNull(region);
            if (minY > maxY) throw new IllegalArgumentException("Inverted section height");
            this.region = region;
            this.minY = minY;
            this.maxY = maxY;
        }

        private boolean containsColumn(int x, int z) {
            return x >= region.minX() && x <= region.maxX() && z >= region.minZ() && z <= region.maxZ();
        }

        /** Also allows a consumer to explicitly invalidate a section for its own policy. */
        public void invalidateSection(long key) {
            checkOpen();
            if (!reconcile && containsColumn(SectionPos.x(key), SectionPos.z(key))
                    && SectionPos.y(key) >= minY && SectionPos.y(key) <= maxY) sections.add(key);
        }

        private void requestReconcile() {
            reconcile = true;
            sections.clear();
            columns.clear();
        }

        /** Null means no work. A reconcile result supersedes all earlier key deltas. */
        public Changes poll() {
            checkOpen();
            if (!reconcile && sections.isEmpty() && columns.isEmpty()) return null;
            var result = new Changes(worldEpoch, reconcile, sections.toLongArray(), columns.toLongArray());
            reconcile = false;
            sections.clear();
            columns.clear();
            return result;
        }

        private void checkOpen() {
            requireOwner();
            if (closed) throw new IllegalStateException("Section subscription is closed");
        }

        @Override
        public void close() {
            requireOwner();
            if (closed) return;
            closed = true;
            subscriptions.remove(this);
            sections.clear();
            columns.clear();
        }
    }
}
