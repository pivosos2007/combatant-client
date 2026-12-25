/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import combatant.client.features.relations.PlayerRelations;
import combatant.client.util.item.EnchantUtil;
import combatant.client.util.player.PlayerHealthResolver;
import combatant.client.util.player.effect.StatusEffectTracker;
import combatant.client.util.player.effect.StatusEffectView;
import combatant.client.util.pvp.PvpTargetState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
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
import java.util.function.Function;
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
    private long nextFactRevision;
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
        List<T> live = selectEntities(region, type, limit, coverage);
        boolean truncated = live.size() > limit;
        List<EntityState> states = new ArrayList<>(Math.min(live.size(), limit));
        for (int i = 0; i < Math.min(live.size(), limit); i++) states.add(snapshot(live.get(i)));
        Coverage status = coverage.complete() && !truncated ? Coverage.COMPLETE
                : coverage.loadedChunks() == 0 && states.isEmpty() ? Coverage.UNKNOWN : Coverage.PARTIAL;
        return new WorldEntitySnapshot(stamp(), status, coverage.loadedChunks(), coverage.requestedChunks(), truncated, states);
    }

    private <T extends Entity> List<T> selectEntities(AABB region, Class<T> type, int limit, RegionCoverage coverage) {
        List<T> live = new ArrayList<>();
        int probeLimit = limit == Integer.MAX_VALUE ? limit : limit + 1;
        // Vanilla's section lookup walks every requested X column. For a wide sparse request,
        // the authoritative entity lookup bounds the work by actual client entities instead.
        if (coverage.requested().width() > level.getEntityCount()) {
            captureWide(region, type, probeLimit, live);
        } else {
            level.getEntities(EntityTypeTest.forClass(type), region, entity -> !entity.isRemoved(), live, probeLimit);
        }
        return live;
    }

    /** Captures semantic item metadata for a caller-selected region, without render visibility filtering. */
    public WorldVisualFacts.Region<WorldVisualFacts.Drop> captureDropFacts(AABB region, int limit) {
        requireActive();
        if (limit < 1 || !validRegion(region)) throw new IllegalArgumentException("Invalid world capture");
        RegionCoverage coverage = coverage(region);
        List<ItemEntity> live = selectEntities(region, ItemEntity.class, limit, coverage);
        var batch = captureFacts(live, ItemEntity.class, limit, this::dropFact);
        Coverage status = coverage.complete() && !batch.truncated() ? Coverage.COMPLETE
                : coverage.loadedChunks() == 0 && batch.entities().isEmpty() ? Coverage.UNKNOWN : Coverage.PARTIAL;
        return new WorldVisualFacts.Region<>(batch, status, coverage.loadedChunks(), coverage.requestedChunks());
    }

    /** All currently tracked client players, subject to the caller's result limit. */
    public WorldVisualFacts.Batch<WorldVisualFacts.PlayerLabel> capturePlayerLabelFacts(int limit) {
        requireActive();
        return captureFacts(level.players(), Player.class, limit, this::playerLabelFact);
    }

    /** Client-observed TNT, not a guarantee of TNT absence in unobserved world regions. */
    public WorldVisualFacts.Batch<WorldVisualFacts.Tnt> captureTntFacts(int limit) {
        requireActive();
        return captureFacts(((WorldViewOwner) level).combatant$observedEntities(), PrimedTnt.class,
                limit, this::tntFact);
    }

    private <E extends Entity, F> WorldVisualFacts.Batch<F> captureFacts(Iterable<? extends Entity> source,
            Class<E> type, int limit, Function<E, F> capture) {
        if (limit < 1) throw new IllegalArgumentException("Invalid entity limit");
        List<F> facts = new ArrayList<>();
        boolean truncated = false;
        for (Entity entity : source) {
            if (entity.isRemoved() || !type.isInstance(entity)) continue;
            if (facts.size() == limit) {
                truncated = true;
                break;
            }
            facts.add(capture.apply(type.cast(entity)));
        }
        return new WorldVisualFacts.Batch<>(stamp(), facts, truncated);
    }

    private WorldVisualFacts.Drop dropFact(ItemEntity entity) {
        EntityIdentity id = identity(entity);
        VisualRevisions entry = observedEntities.get(id.networkId()).visual();
        entry.drop = revise(entry.drop, itemMetadata(entity.getItem()));
        return new WorldVisualFacts.Drop(snapshot(entity, id, entry.drop.value().item()), entry.drop);
    }

    private static WorldVisualFacts.ItemMetadata itemMetadata(ItemStack stack) {
        var name = WorldVisualFacts.Text.capture(stack.getHoverName());
        var item = new ItemState(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(),
                stack.getDamageValue(), stack.getMaxDamage(), name.plain());
        List<WorldVisualFacts.Enchantment> enchantments = new ArrayList<>();
        if (!stack.isEmpty()) {
            for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
                var enchantment = entry.getKey();
                int level = entry.getIntValue();
                if (level <= 0) continue;
                String id = enchantment.unwrapKey().map(key -> key.identifier().toString()).orElse("");
                enchantments.add(new WorldVisualFacts.Enchantment(id, level, enchantment.value().getMaxLevel(),
                        EnchantUtil.isInvalidLevel(enchantment, level)));
            }
        }
        return new WorldVisualFacts.ItemMetadata(item,
                stack.getOrDefault(DataComponents.RARITY, Rarity.COMMON).name(), stack.isEnchanted(), name, enchantments);
    }

    /**
     * Captures equipment and the existing HUD effect subset on demand. The caller must
     * arrange the existing effect tracker synchronization before requesting effect facts.
     * Returns null for a stale player identity.
     */
    public WorldVisualFacts.PlayerDetails capturePlayerDetails(EntityIdentity id) {
        if (!(resolveLiveEntity(id) instanceof Player player)) return null;
        VisualRevisions entry = observedEntities.get(id.networkId()).visual();
        var equipment = List.of(
                equipmentFact(player, EquipmentSlot.FEET),
                equipmentFact(player, EquipmentSlot.LEGS),
                equipmentFact(player, EquipmentSlot.CHEST),
                equipmentFact(player, EquipmentSlot.HEAD),
                equipmentFact(player, EquipmentSlot.OFFHAND),
                equipmentFact(player, EquipmentSlot.MAINHAND));
        List<WorldVisualFacts.Effect> effects = new ArrayList<>();
        for (var effect : StatusEffectView.collectHudEffects(player)) {
            var holder = effect.getEffect();
            effects.add(new WorldVisualFacts.Effect(holder.unwrapKey().map(key -> key.identifier().toString()).orElse(""),
                    holder.value().getDescriptionId(), effect.getAmplifier(), effect.getDuration(),
                    StatusEffectTracker.shouldHideDuration(player.getId(), holder)));
        }
        entry.equipment = revise(entry.equipment, equipment);
        entry.effects = revise(entry.effects, List.copyOf(effects));
        return new WorldVisualFacts.PlayerDetails(stamp(), id, entry.equipment, entry.effects);
    }

    private static WorldVisualFacts.Equipment equipmentFact(Player player, EquipmentSlot slot) {
        ItemStack stack = player.getItemBySlot(slot);
        return new WorldVisualFacts.Equipment(slot.name(), stack.isEmpty() ? null : itemMetadata(stack));
    }

    private WorldVisualFacts.PlayerLabel playerLabelFact(Player player) {
        EntityIdentity id = identity(player);
        VisualRevisions entry = observedEntities.get(id.networkId()).visual();
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(player.getUUID());
        String name = player.getGameProfile().name();
        PlayerRelations relations = PlayerRelations.get();
        var relation = new WorldVisualFacts.Relations(relations.isFriend(name), relations.isEnemy(name),
                relations.isStaff(name), relations.isBedwarsSelf(name), relations.isBedwarsEnemy(name));
        var metadata = new WorldVisualFacts.PlayerMetadata(name,
                WorldVisualFacts.Text.capture(player.getDisplayName()),
                WorldVisualFacts.Text.capture(info == null ? null : info.getTabListDisplayName()),
                info == null ? -1 : info.getLatency(),
                info == null || info.getGameMode() == null ? null : info.getGameMode().name(),
                player.isCreative() || (info != null && info.getGameMode() == GameType.CREATIVE),
                PvpTargetState.isTargetInPvp(player.getUUID()), relation);
        var health = new WorldVisualFacts.PlayerHealth(PlayerHealthResolver.resolve(player), player.getMaxHealth());
        entry.player = revise(entry.player, metadata);
        entry.health = revise(entry.health, health);
        return new WorldVisualFacts.PlayerLabel(snapshot(player, id, null), entry.player, entry.health);
    }

    private WorldVisualFacts.Tnt tntFact(PrimedTnt tnt) {
        EntityIdentity id = identity(tnt);
        VisualRevisions entry = observedEntities.get(id.networkId()).visual();
        entry.fuse = revise(entry.fuse, tnt.getFuse());
        return new WorldVisualFacts.Tnt(snapshot(tnt, id, null), entry.fuse, tnt.getBbHeight());
    }

    private <T> WorldVisualFacts.Revisioned<T> revise(WorldVisualFacts.Revisioned<T> previous, T value) {
        if (previous != null && previous.value().equals(value)) return previous;
        return new WorldVisualFacts.Revisioned<>(++nextFactRevision, value);
    }

    /**
     * Borrows a live entity for a client-thread operation such as native item asset extraction.
     * Returns null if the identity is stale or no longer resolves through the ordinary entity lookup.
     */
    public Entity resolveLiveEntity(EntityIdentity id) {
        requireActive();
        if (id == null || id.worldEpoch() != worldEpoch) return null;
        Entity entity = level.getEntity(id.networkId());
        TrackedIdentity entry = observedEntities.get(id.networkId());
        if (entity == null || entity.isRemoved() || entry == null || entry.entity().get() != entity
                || entry.generation() != id.generation() || !entity.getUUID().equals(id.uuid())) return null;
        return entity;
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
        return snapshot(entity, identity, item);
    }

    private EntityState snapshot(Entity entity, EntityIdentity identity, ItemState item) {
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

    private static final class TrackedIdentity {
        private final WeakReference<Entity> entity;
        private final long generation;
        private VisualRevisions visual;

        private TrackedIdentity(WeakReference<Entity> entity, long generation) {
            this.entity = entity;
            this.generation = generation;
        }

        WeakReference<Entity> entity() { return entity; }
        long generation() { return generation; }

        VisualRevisions visual() {
            if (visual == null) visual = new VisualRevisions();
            return visual;
        }
    }

    private static final class VisualRevisions {
        private WorldVisualFacts.Revisioned<WorldVisualFacts.ItemMetadata> drop;
        private WorldVisualFacts.Revisioned<WorldVisualFacts.PlayerMetadata> player;
        private WorldVisualFacts.Revisioned<WorldVisualFacts.PlayerHealth> health;
        private WorldVisualFacts.Revisioned<Integer> fuse;
        private WorldVisualFacts.Revisioned<List<WorldVisualFacts.Equipment>> equipment;
        private WorldVisualFacts.Revisioned<List<WorldVisualFacts.Effect>> effects;
    }
}
