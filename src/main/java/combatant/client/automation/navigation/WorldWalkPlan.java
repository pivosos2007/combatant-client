/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.navigation;

import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.task.TaskScope;
import combatant.client.runtime.time.MonotonicClock;
import combatant.client.util.schematic.walk.LevelWalkTerrain;
import combatant.client.util.schematic.walk.WalkPathfinder;
import combatant.client.util.schematic.walk.WalkTerrain;
import combatant.client.util.world.observation.BlockShapeCacheEpoch;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldBlockQueries;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Client-owned planning session. A worker slice owns the search until its result is published. */
final class WorldWalkPlan implements AutoCloseable {
    enum Status { PENDING, READY, FALLBACK }
    record Progress(Status status, int expanded, long[] path, boolean partial) { }

    private static final int SECTION_BYTES = 16 * 16 * 16;
    private final int sectionBudget;
    private final TaskScope scope = new TaskScope(1);
    private final long worldEpoch;
    private final long shapeEpoch;
    private final TagFacts tags;
    private final LevelWalkTerrain live;
    private final Worker worker;
    private final Map<Long, WorldBlockQueries.SectionRevision> versions = new HashMap<>();
    private final ArrayDeque<Long> pending = new ArrayDeque<>();
    private TaskScope.Task task;
    private Slice accepted;
    private int expanded;
    private boolean ready;

    static WorldWalkPlan start(LevelWalkTerrain live, long start, long goal, int maxDrop, int maxNodes,
                               boolean allowPartial, int snapshotByteBudget) {
        var level = Minecraft.getInstance().level;
        if (level == null || level.isDebug() || snapshotByteBudget < SECTION_BYTES) return null;
        long shapeEpoch = BlockShapeCacheEpoch.stableRevision();
        if (shapeEpoch < 0) return null;
        return new WorldWalkPlan(live, ClientWorldView.of(level).worldEpoch(), shapeEpoch, TagFacts.capture(),
                new Worker(level.getMinY(), level.getMaxY(), start, goal, maxDrop, maxNodes, allowPartial),
                snapshotByteBudget / SECTION_BYTES);
    }

    private WorldWalkPlan(LevelWalkTerrain live, long worldEpoch, long shapeEpoch, TagFacts tags, Worker worker,
                          int sectionBudget) {
        this.live = live;
        this.worldEpoch = worldEpoch;
        this.shapeEpoch = shapeEpoch;
        this.tags = tags;
        this.worker = worker;
        this.sectionBudget = sectionBudget;
    }

    Progress advance(long deadline) {
        var view = ClientWorldView.current();
        if (view == null || view.worldEpoch() != worldEpoch || !BlockShapeCacheEpoch.current(shapeEpoch)) return fallback();
        if (task != null) {
            if (!task.isDone()) return waiting();
            if (worker.failure != null) throw FailureBoundary.propagate(worker.failure);
            if (!task.tryCommit(() -> accepted = worker.result) || accepted == null) {
                throw new IllegalStateException("Detached walk search failed");
            }
            task = null;
            Slice result = accepted;
            accepted = null;
            expanded = result.expanded();
            if (result.unsupported()) return fallback();
            if (result.status() != WalkPathfinder.Search.RUNNING) {
                if (!tags.equals(TagFacts.capture()) || !dependenciesCurrent(view.blocks())) return fallback();
                ready = true;
                return new Progress(Status.READY, expanded, result.path(), result.partial());
            }
            for (long key : result.missing()) pending.addLast(key);
        }
        if (!pending.isEmpty()) {
            if (!tags.equals(TagFacts.capture())) return fallback();
            var blocks = view.blocks();
            while (!pending.isEmpty() && !MonotonicClock.reached(MonotonicClock.nowNanos(), deadline)) {
                long key = pending.removeFirst();
                if (versions.size() >= sectionBudget) return fallback();
                var before = blocks.revision(key);
                byte[] cells = new byte[SECTION_BYTES];
                if (!live.fillDetachedSection(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key), cells)) return fallback();
                if (!Objects.equals(before, blocks.revision(key))) return fallback();
                versions.put(key, before);
                worker.terrain.publish(key, cells);
            }
            if (!BlockShapeCacheEpoch.current(shapeEpoch) || !tags.equals(TagFacts.capture())) return fallback();
            if (!pending.isEmpty()) return waiting();
        }
        try {
            task = scope.submit(Util.backgroundExecutor().service(), worker::run);
        } catch (RejectedExecutionException rejected) {
            return fallback();
        }
        return waiting();
    }

    private boolean dependenciesCurrent(WorldBlockQueries blocks) {
        for (var entry : versions.entrySet()) {
            var status = blocks.compareRevision(entry.getKey(), entry.getValue());
            if (status != (entry.getValue() == null ? WorldBlockQueries.SectionStatus.UNAVAILABLE
                    : WorldBlockQueries.SectionStatus.CURRENT)) return false;
        }
        return BlockShapeCacheEpoch.current(shapeEpoch);
    }

    private Progress waiting() { return new Progress(Status.PENDING, expanded, null, false); }
    private Progress fallback() { return new Progress(Status.FALLBACK, expanded, null, false); }

    /** Borrowed by the owner for route smoothing after dependency validation, before close. */
    WalkTerrain commitTerrain(WalkTerrain fallback) {
        if (!ready) throw new IllegalStateException("Walk result is not ready");
        return (x, y, z) -> worker.terrain.cellOr(x, y, z, fallback);
    }

    @Override public void close() {
        scope.close();
        ready = false;
        task = null;
        accepted = null;
        pending.clear();
        versions.clear();
    }

    // Only the owner retains registry objects; no tag or block-state references enter the worker.
    private record TagFacts(Set<Block> climbable, Set<Fluid> water) {
        static TagFacts capture() {
            Set<Block> climbable = new HashSet<>();
            BuiltInRegistries.BLOCK.getTagOrEmpty(BlockTags.CLIMBABLE).forEach(holder -> climbable.add(holder.value()));
            Set<Fluid> water = new HashSet<>();
            BuiltInRegistries.FLUID.getTagOrEmpty(FluidTags.WATER).forEach(holder -> water.add(holder.value()));
            return new TagFacts(Set.copyOf(climbable), Set.copyOf(water));
        }
    }

    private record Slice(int status, int expanded, long[] missing, long[] path, boolean partial,
                         boolean unsupported) { }

    private static final class Worker {
        private final DetachedTerrain terrain;
        private final WalkPathfinder.Search search;
        private final boolean allowPartial;
        private volatile Slice result;
        private volatile Throwable failure;

        Worker(int minY, int maxY, long start, long goal, int maxDrop, int maxNodes, boolean allowPartial) {
            this.terrain = new DetachedTerrain(minY, maxY);
            this.search = new WalkPathfinder.Search(terrain);
            this.allowPartial = allowPartial;
            search.startPath(start, goal, maxDrop, maxNodes, null);
        }

        void run(TaskScope.Task task) {
            result = null;
            failure = null;
            try {
                terrain.beginExpansion();
                task.checkCancelled();
                search.step(MonotonicClock.nowNanos() + WalkNavigationHandle.PLAN_BUDGET_NANOS);
                task.checkCancelled();
                int status = search.status();
                boolean partial = status == WalkPathfinder.Search.FAILED;
                long[] path = status == WalkPathfinder.Search.FOUND ? search.path()
                        : partial && allowPartial ? search.partialPath() : null;
                result = new Slice(status, search.expanded(), terrain.missingKeys(), path, partial, terrain.unsupported);
            } catch (RuntimeException | Error cause) {
                failure = cause;
                throw cause;
            }
        }
    }

    /** Arrays are written once by the owner; map ownership alternates at task completion/submission. */
    private static final class DetachedTerrain implements WalkPathfinder.DeferredTerrain {
        private final int minY;
        private final int maxY;
        private final Long2ObjectOpenHashMap<byte[]> sections = new Long2ObjectOpenHashMap<>();
        private final LongLinkedOpenHashSet missing = new LongLinkedOpenHashSet();
        private long cachedKey;
        private byte[] cachedCells;
        private boolean unsupported;

        DetachedTerrain(int minY, int maxY) {
            this.minY = minY;
            this.maxY = maxY;
        }

        void publish(long key, byte[] cells) { sections.put(key, cells); }

        @Override public byte cell(int x, int y, int z) {
            if (y < minY || y >= maxY) return WalkTerrain.UNKNOWN;
            long key = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            byte[] cells = section(key);
            if (cells == null) {
                missing.add(key);
                return WalkTerrain.UNKNOWN;
            }
            byte value = cells[(y & 15) << 8 | (z & 15) << 4 | x & 15];
            if (value == LevelWalkTerrain.DETACHED_UNSUPPORTED) {
                unsupported = true;
                return WalkTerrain.UNKNOWN;
            }
            return value;
        }

        private byte[] section(long key) {
            if (cachedCells != null && cachedKey == key) return cachedCells;
            byte[] cells = sections.get(key);
            if (cells != null) {
                cachedKey = key;
                cachedCells = cells;
            }
            return cells;
        }

        byte cellOr(int x, int y, int z, WalkTerrain fallback) {
            if (y < minY || y >= maxY) return WalkTerrain.UNKNOWN;
            byte[] cells = section(SectionPos.asLong(x >> 4, y >> 4, z >> 4));
            if (cells == null) return fallback.cell(x, y, z);
            byte value = cells[(y & 15) << 8 | (z & 15) << 4 | x & 15];
            return value == LevelWalkTerrain.DETACHED_UNSUPPORTED ? fallback.cell(x, y, z) : value;
        }

        @Override public void beginExpansion() {
            missing.clear();
            unsupported = false;
        }
        @Override public boolean expansionReady() { return missing.isEmpty() && !unsupported; }
        long[] missingKeys() { return missing.toLongArray(); }
    }
}
