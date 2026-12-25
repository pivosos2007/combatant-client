/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.ChunkRegion;
import combatant.client.util.world.observation.WorldBlockQueries;
import combatant.client.util.world.observation.WorldSectionChanges;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.function.Predicate;

/**
 * Main-thread, budgeted scanner for already loaded client world chunk sections.
 *
 * <p>This is not a worker thread and does not request chunk rebuilds.
 * Sodium/renderer observations can still feed caches opportunistically, while this
 * scanner provides deterministic catch-up for enable, setting changes and newly
 * reachable sections. Steady-state updates are pulled from a world-owned subscription;
 * full region reconciliation occurs only when interest or the chunk window changes.</p>
 */
public final class WorldSectionBlockScanner {
    private final ArrayDeque<Long> queue = new ArrayDeque<>();
    private final LongOpenHashSet queuedSections = new LongOpenHashSet();
    private final Long2ObjectOpenHashMap<WorldBlockQueries.SectionRevision> scannedSections = new Long2ObjectOpenHashMap<>();
    private long epoch = -1;
    private WorldSectionChanges.Subscription subscription;
    private ChunkRegion requested;
    private int minSectionY, maxSectionY, centerChunkX, centerChunkZ, centerSectionY;

    private void bind(ClientWorldView view) {
        if (epoch != view.worldEpoch()) {
            reset();
            epoch = view.worldEpoch();
        }
    }

    public void reset() {
        clearInterest();
        requested = null;
        epoch = -1;
    }

    private void clearInterest() {
        if (subscription != null) {
            subscription.close();
            subscription = null;
        }
        queue.clear();
        queuedSections.clear();
        scannedSections.clear();
    }

    public void forget(BlockPos pos) {
        if (pos == null) {
            return;
        }
        long key = SectionPos.asLong(pos);
        scannedSections.remove(key);
        if (subscription != null) subscription.invalidateSection(key);
    }

    public void enqueueAround(Minecraft client, int horizontalBlockRadius, int minY, int maxY) {
        if (client == null || client.level == null || client.player == null) {
            return;
        }

        ClientLevel world = client.level;
        ClientWorldView view = ClientWorldView.of(world);
        bind(view);
        long radius = Math.max(1L, horizontalBlockRadius);
        int chunkRadius = (int) ((radius + 15) >> 4);
        centerChunkX = SectionPos.blockToSectionCoord(client.player.getBlockX());
        centerChunkZ = SectionPos.blockToSectionCoord(client.player.getBlockZ());

        int clampedMinY = Math.max(world.getMinY(), Math.min(minY, maxY));
        int clampedMaxY = Math.min(world.getMaxY() - 1, Math.max(minY, maxY));
        if (clampedMinY > clampedMaxY) {
            reset();
            return;
        }

        minSectionY = SectionPos.blockToSectionCoord(clampedMinY);
        maxSectionY = SectionPos.blockToSectionCoord(clampedMaxY);
        centerSectionY = SectionPos.blockToSectionCoord(client.player.getBlockY());

        requested = new ChunkRegion(centerChunkX - chunkRadius, centerChunkZ - chunkRadius,
                centerChunkX + chunkRadius, centerChunkZ + chunkRadius);
        collectChanges(view);
    }

    private void collectChanges(ClientWorldView view) {
        if (requested == null) return;
        ChunkRegion region = requested.intersection(view.chunkWindow());
        if (region == null) {
            clearInterest();
            return;
        }
        if (subscription == null) subscription = view.subscribeSections(region, minSectionY, maxSectionY);
        else subscription.retarget(region, minSectionY, maxSectionY);
        var changes = subscription.poll();
        if (changes == null) return;
        WorldBlockQueries queries = view.blocks();
        if (changes.reconcile()) {
            reconcileRegion(queries, region);
            return;
        }
        for (long key : changes.columns()) {
            enqueueColumnEdge(queries, SectionPos.x(key), SectionPos.z(key), minSectionY, maxSectionY, centerSectionY);
        }
        for (long key : changes.sections()) {
            enqueueSection(queries, SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
        }
    }

    private void reconcileRegion(WorldBlockQueries queries, ChunkRegion region) {
        scannedSections.long2ObjectEntrySet().removeIf(entry -> !inside(entry.getLongKey(), region, minSectionY, maxSectionY));
        queue.removeIf(key -> {
            if (inside(key, region, minSectionY, maxSectionY)) return false;
            queuedSections.remove(key.longValue());
            return true;
        });

        int firstRing = Math.max(Math.max(region.minX() - centerChunkX, centerChunkX - region.maxX()),
                Math.max(region.minZ() - centerChunkZ, centerChunkZ - region.maxZ()));
        int lastRing = Math.max(Math.max(Math.abs(region.minX() - centerChunkX), Math.abs(region.maxX() - centerChunkX)),
                Math.max(Math.abs(region.minZ() - centerChunkZ), Math.abs(region.maxZ() - centerChunkZ)));
        for (int ring = Math.max(0, firstRing); ring <= lastRing; ring++) {
            int north = centerChunkZ - ring, south = centerChunkZ + ring;
            int west = centerChunkX - ring, east = centerChunkX + ring;
            for (int x = Math.max(west, region.minX()); x <= Math.min(east, region.maxX()); x++) {
                if (north >= region.minZ() && north <= region.maxZ())
                    enqueueColumnEdge(queries, x, north, minSectionY, maxSectionY, centerSectionY);
                if (south != north && south >= region.minZ() && south <= region.maxZ())
                    enqueueColumnEdge(queries, x, south, minSectionY, maxSectionY, centerSectionY);
            }
            for (int z = Math.max(north + 1, region.minZ()); z <= Math.min(south - 1, region.maxZ()); z++) {
                if (west >= region.minX() && west <= region.maxX())
                    enqueueColumnEdge(queries, west, z, minSectionY, maxSectionY, centerSectionY);
                if (east != west && east >= region.minX() && east <= region.maxX())
                    enqueueColumnEdge(queries, east, z, minSectionY, maxSectionY, centerSectionY);
            }
        }
    }

    private static boolean inside(long key, ChunkRegion region, int minY, int maxY) {
        return SectionPos.x(key) >= region.minX() && SectionPos.x(key) <= region.maxX()
                && SectionPos.z(key) >= region.minZ() && SectionPos.z(key) <= region.maxZ()
                && SectionPos.y(key) >= minY && SectionPos.y(key) <= maxY;
    }

    public int drain(
            Minecraft client,
            int maxSections,
            Predicate<BlockState> targetPredicate,
            ResultConsumer consumer
    ) {
        if (client == null || client.level == null || maxSections <= 0 || targetPredicate == null || consumer == null) {
            return 0;
        }

        ClientWorldView view = ClientWorldView.of(client.level);
        bind(view);
        collectChanges(view);
        WorldBlockQueries queries = view.blocks();
        int processed = 0;
        int attempted = 0;
        while (attempted < maxSections && !queue.isEmpty()) {
            attempted++;
            long sectionKey = queue.removeFirst();
            queuedSections.remove(sectionKey);
            var revision = queries.visitSection(sectionKey, targetPredicate, (x, y, z, state) -> {
                consumer.accept(new BlockPos(x, y, z), state);
                return true;
            });
            if (revision != null) {
                scannedSections.put(sectionKey, revision);
                processed++;
            } else {
                scannedSections.remove(sectionKey);
            }
        }
        return processed;
    }

    private void enqueueColumnEdge(WorldBlockQueries queries, int chunkX, int chunkZ, int minSectionY, int maxSectionY, int centerSectionY) {
        int center = Math.max(minSectionY, Math.min(maxSectionY, centerSectionY));
        enqueueSection(queries, chunkX, center, chunkZ);
        int maxOffset = Math.max(center - minSectionY, maxSectionY - center);
        for (int offset = 1; offset <= maxOffset; offset++) {
            int up = center + offset;
            if (up <= maxSectionY) enqueueSection(queries, chunkX, up, chunkZ);
            int down = center - offset;
            if (down >= minSectionY) enqueueSection(queries, chunkX, down, chunkZ);
        }
    }

    private void enqueueSection(WorldBlockQueries queries, int sectionX, int sectionY, int sectionZ) {
        long key = SectionPos.asLong(sectionX, sectionY, sectionZ);
        var status = queries.compareRevision(key, scannedSections.get(key));
        if (status == WorldBlockQueries.SectionStatus.UNAVAILABLE) {
            scannedSections.remove(key);
            return;
        }
        if (status == WorldBlockQueries.SectionStatus.CURRENT || !queuedSections.add(key)) return;
        queue.addLast(key);
    }

    @FunctionalInterface
    public interface ResultConsumer {
        void accept(BlockPos pos, BlockState state);
    }
}
