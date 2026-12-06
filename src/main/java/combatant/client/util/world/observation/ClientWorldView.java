/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

import static combatant.client.util.world.observation.WorldEntitySnapshot.*;

/**
 * Live queries against the active ClientLevel, on the client thread only.
 * The level owns this view; detached snapshots may be retained after the level is replaced.
 */
public final class ClientWorldView {
    private static final AtomicLong NEXT_EPOCH = new AtomicLong();

    private final ClientLevel level;
    private final long worldEpoch = NEXT_EPOCH.incrementAndGet();
    private final String dimension;
    private final WorldCollisionQueries collisions;
    private final WorldBlockQueries blocks;
    private final WorldSectionChanges sectionChanges = new WorldSectionChanges(worldEpoch);
    private final WorldEnvironmentQueries environment;
    private final Map<Integer, TrackedIdentity> observedEntities = new HashMap<>();
    private long nextGeneration;
    private long captureRevision;
    private long observedWorldRevision;
    private long entityTick;

    /** Constructed once by the ClientLevel lifecycle bridge. */
    public ClientWorldView(ClientLevel level) {
        this.level = level;
        this.dimension = level.dimension().identifier().toString();
        this.collisions = new WorldCollisionQueries(this, level);
        this.blocks = new WorldBlockQueries(this, level);
        this.environment = new WorldEnvironmentQueries(this, level);
    }

    /** Returns null when no client world is active. */
    public static ClientWorldView current() {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) throw new IllegalStateException("World query outside client thread");
        return client.level == null ? null : of(client.level);
    }

    public static ClientWorldView of(ClientLevel level) {
        ClientWorldView view = ((WorldViewOwner) level).combatant$worldView();
        view.requireActive();
        return view;
    }

    public long worldEpoch() {
        requireActive();
        return worldEpoch;
    }

    /** Tests actual client chunk storage without requesting a placeholder or loading a chunk. */
    public boolean isChunkLoaded(int chunkX, int chunkZ) {
        requireActive();
        return hasChunk(chunkX, chunkZ);
    }

    public boolean isBlockKnown(BlockPos pos) {
        requireActive();
        return level.isOutsideBuildHeight(pos) || hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    public WorldBlockQueries blocks() {
        requireActive();
        return blocks;
    }

    /** Interest in block-content changes; consumer closes on disable or world replacement. */
    public WorldSectionChanges.Subscription subscribeSections(ChunkRegion region, int minSectionY, int maxSectionY) {
        requireActive();
        return sectionChanges.subscribe(region, minSectionY, maxSectionY);
    }

    WorldSectionChanges sectionChanges() { return sectionChanges; }

    /** Lifecycle bridges publish changes; consumers pull only on the active client thread. */
    public void observeChunkChange(int x, int z) {
        observeWorldChange();
        sectionChanges.columnChanged(x, z);
    }

    public void observeChunkWindowChange() {
        observeWorldChange();
        sectionChanges.windowChanged();
    }

    public WorldEnvironmentQueries environment() {
        requireActive();
        return environment;
    }

    long entityTick() { return entityTick; }

    public WorldCollisionQueries collisions() {
        requireActive();
        return collisions;
    }

    /** Existing gameplay consumers may borrow live entities only within the current client-thread operation. */
    public List<Entity> liveEntities(Entity excluded, AABB region, Predicate<? super Entity> filter) {
        requireActive();
        return level.getEntities(excluded, region, filter);
    }

    /** Client-thread borrowed live entities from the authoritative lookup, not render visibility. */
    public <T extends Entity> List<T> liveObservedEntities(Class<T> type, Predicate<? super T> filter) {
        requireActive();
        List<T> result = new ArrayList<>();
        for (Entity entity : ((WorldViewOwner) level).combatant$observedEntities()) {
            if (!entity.isRemoved() && type.isInstance(entity)) {
                T typed = type.cast(entity);
                if (filter.test(typed)) result.add(typed);
            }
        }
        return result;
    }

    /** The vanilla cache window includes missing chunks; it is not a loaded-world guarantee. */
    public ChunkRegion chunkWindow() {
        requireActive();
        return ((ChunkWindowOwner) level.getChunkSource()).combatant$chunkWindow();
    }

    public record RegionCoverage(ChunkRegion requested, int loadedChunks) {
        public long requestedChunks() { return requested.count(); }
        public boolean complete() { return loadedChunks == requestedChunks(); }
    }

    /** Early-exit coverage check for a live query; does not load chunks. */
    public boolean isRegionKnown(AABB region) {
        requireActive();
        return regionLoaded(region);
    }

    public RegionCoverage coverage(AABB region) {
        requireActive();
        if (!validRegion(region)) throw new IllegalArgumentException("Invalid world region");
        ChunkRegion requested = ChunkRegion.covering(region);
        ChunkRegion accessible = requested.intersection(chunkWindow());
        int loaded = 0;
        if (accessible != null) {
            for (int x = accessible.minX(); x <= accessible.maxX(); x++) {
                for (int z = accessible.minZ(); z <= accessible.maxZ(); z++) {
                    if (hasChunk(x, z)) loaded++;
                }
            }
        }
        return new RegionCoverage(requested, loaded);
    }

    /** The caller owns the maximum returned entity count. Coverage concerns client data only. */
    public <T extends Entity> WorldEntitySnapshot captureEntities(AABB region, Class<T> type, int limit) {
        requireActive();
        if (limit < 1 || !validRegion(region)) throw new IllegalArgumentException("Invalid world capture");
        RegionCoverage coverage = coverage(region);
        List<T> live = new ArrayList<>();
        int probeLimit = limit == Integer.MAX_VALUE ? limit : limit + 1;
        // Vanilla's section lookup walks every requested X column. For a wide sparse request,
        // the authoritative entity lookup bounds the work by actual client entities instead.
        if (coverage.requested().width() > level.getEntityCount()) {
            captureWide(region, type, probeLimit, live);
        } else {
            level.getEntities(EntityTypeTest.forClass(type), region, entity -> !entity.isRemoved(), live, probeLimit);
        }
        boolean truncated = live.size() > limit;
        List<EntityState> states = new ArrayList<>(Math.min(live.size(), limit));
        for (int i = 0; i < Math.min(live.size(), limit); i++) states.add(snapshot(live.get(i)));
        Coverage status = coverage.complete() && !truncated ? Coverage.COMPLETE
                : coverage.loadedChunks() == 0 && states.isEmpty() ? Coverage.UNKNOWN : Coverage.PARTIAL;
        return new WorldEntitySnapshot(stamp(), status, coverage.loadedChunks(), coverage.requestedChunks(), truncated, states);
    }

    private <T extends Entity> void captureWide(AABB region, Class<T> type, int limit, List<T> result) {
        for (Entity entity : ((WorldViewOwner) level).combatant$observedEntities()) {
            if (!type.isInstance(entity) || !entity.getBoundingBox().intersects(region)) continue;
            if (!entity.isRemoved()) result.add(type.cast(entity));
            if (result.size() >= limit) return;
            if (entity instanceof EnderDragon dragon) {
                for (var part : dragon.getSubEntities()) {
                    if (type.isInstance(part) && !part.isRemoved()) result.add(type.cast(part));
                    if (result.size() >= limit) return;
                }
            }
        }
    }

    /** World identity only; does not establish that captured content remains current. */
    public boolean isWorldCurrent(WorldObservationStamp observation) {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) throw new IllegalStateException("World query outside client thread");
        return observation != null && client.level == level && observation.worldEpoch() == worldEpoch;
    }

    /** Conservative validity check for live predictions, not a local section dependency token. */
    public boolean isObservationCurrent(WorldObservationStamp observation) {
        return isWorldCurrent(observation)
                && observation.gameTick() == level.getGameTime() && observation.entityTick() == entityTick
                && observation.observedWorldRevision() == observedWorldRevision;
    }

    public WorldObservationStamp observation() {
        requireActive();
        return stamp();
    }

    public EntityIdentity identity(Entity entity) {
        requireActive();
        if (entity.level() != level || entity.isRemoved()) throw new IllegalArgumentException("Entity outside active world");
        int id = entity.getId();
        TrackedIdentity entry = observedEntities.get(id);
        if (entry == null || entry.entity().get() != entity) {
            entry = new TrackedIdentity(new WeakReference<>(entity), ++nextGeneration);
            observedEntities.put(id, entry);
        }
        return new EntityIdentity(worldEpoch, id, entity.getUUID(), entry.generation());
    }

    /** Called by client-world hooks; this coarse counter is not a cache validity token. */
    public void observeWorldChange() {
        observedWorldRevision++;
    }

    public void observeEntityRemoval(int id) {
        observedEntities.remove(id);
        observeWorldChange();
    }

    public void observeEntityTick() {
        entityTick++;
        if (!observedEntities.isEmpty()) {
            observedEntities.values().removeIf(entry -> {
                Entity entity = entry.entity().get();
                return entity == null || entity.isRemoved();
            });
        }
        observeWorldChange();
    }

    private EntityState snapshot(Entity entity) {
        EntityIdentity identity = identity(entity);
        ItemState item = null;
        if (entity instanceof ItemEntity dropped) {
            var stack = dropped.getItem();
            item = new ItemState(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(),
                    stack.getDamageValue(), stack.getMaxDamage(), stack.getHoverName().getString());
        }
        Vec3 position = entity.position();
        Vec3 velocity = entity.getDeltaMovement();
        AABB box = entity.getBoundingBox();
        return new EntityState(identity,
                BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(),
                new Vec3(position.x, position.y, position.z), new Vec3(entity.xo, entity.yo, entity.zo),
                new Vec3(velocity.x, velocity.y, velocity.z),
                new AABB(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ),
                entity.getPose().name(), entity.isAlive(), entity.isInvisible(), item);
    }

    WorldObservationStamp stamp() {
        return new WorldObservationStamp(worldEpoch, dimension, level.getGameTime(), entityTick,
                WorldObservationStamp.Phase.LIVE_QUERY,
                ++captureRevision, observedWorldRevision);
    }

    boolean regionLoaded(AABB region) {
        if (!validRegion(region)) return false;
        return regionLoaded(ChunkRegion.covering(region));
    }

    boolean regionLoaded(ChunkRegion requested) {
        if (!chunkWindow().contains(requested) || requested.count() > level.getChunkSource().getLoadedChunksCount()) return false;
        for (int x = requested.minX(); x <= requested.maxX(); x++) {
            for (int z = requested.minZ(); z <= requested.maxZ(); z++) {
                if (!hasChunk(x, z)) return false;
            }
        }
        return true;
    }

    boolean hasChunk(int x, int z) {
        return level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null;
    }

    void requireActive() {
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread() || client.level != level) {
            throw new IllegalStateException("World view outside its active client-thread scope");
        }
    }

    static boolean validRegion(AABB region) {
        return region != null && validCoordinate(region.minX) && validCoordinate(region.maxX)
                && validCoordinate(region.minY) && validCoordinate(region.maxY)
                && validCoordinate(region.minZ) && validCoordinate(region.maxZ);
    }

    static boolean validPoint(Vec3 point) {
        return point != null && validCoordinate(point.x) && validCoordinate(point.y) && validCoordinate(point.z);
    }

    private static boolean validCoordinate(double value) {
        return Double.isFinite(value) && Math.abs(value) <= Level.MAX_LEVEL_SIZE;
    }

    private record TrackedIdentity(WeakReference<Entity> entity, long generation) { }
}
