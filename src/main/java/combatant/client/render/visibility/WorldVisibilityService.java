/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.visibility;

import combatant.client.mixininterface.IVisibilityLivingAccess;
import combatant.client.mixininterface.IVisibilityState;
import combatant.client.render.engine.math.FrustumCulling;
import combatant.client.render.engine.visibility.OcclusionQueryEngine;
import combatant.client.render.engine.visibility.OcclusionSection;
import combatant.client.render.engine.visibility.OcclusionWorld;
import combatant.client.render.engine.visibility.VisibilityViewCacheSet;
import combatant.client.render.engine.visibility.VisibilityViewKey;
import combatant.client.util.world.observation.SectionFactsOwner;
import combatant.client.util.world.observation.WorldSectionFacts;
import combatant.client.util.logging.DebugLog;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Always-on asynchronous visibility service for vanilla and Combatant-owned rendering paths.
 *
 * <p>Entities and block entities are tested conservatively against an immutable snapshot of
 * opaque full cubes in loaded client chunks. Queries run on daemon workers; the render owner
 * only polls completed results and never blocks on a background job. Vanilla entity and
 * block-entity submissions consume the result; Combatant world passes and auxiliary depth
 * captures use {@link #bypassRendering()} when they intentionally render occluded objects.</p>
 */
public final class WorldVisibilityService {
    private static final double SNAPSHOT_MARGIN = 48.0;
    private static final int SNAPSHOT_CHUNK_RADIUS =
            (int) Math.ceil((VisibilityCullingPolicy.TRACE_DISTANCE + SNAPSHOT_MARGIN) / 16.0);
    private static final int JOB_QUEUE_CAPACITY = 1_024;
    private static final AtomicLong CONTENT_REVISION = new AtomicLong(1L);
    private static final WorldVisibilityService INSTANCE = new WorldVisibilityService();

    private static final Set<String> DEFAULT_ENTITY_WHITELIST = Set.of(
            "botania:mana_burst",
            "drg_flares:drg_flares",
            "quark:soul_bead"
    );

    private static final Set<String> DEFAULT_BLOCK_ENTITY_WHITELIST = Set.of(
            "betterend:eternal_pedestal",
            "botania:falling_star",
            "botania:flame_ring",
            "botania:magic_missile",
            "create:hose_pulley",
            "create:rope_pulley",
            "minecraft:beacon",
            "minecraft:end_gateway",
            "minecraft:end_portal",
            "minecraft:conduit"
    );

    private static final Set<String> DEFAULT_TICK_WHITELIST = Set.of(
            "alexscaves:gum_worm",
            "alexscaves:gum_worm_segment",
            "avm_staff:campfire_flame",
            "cinematiccataclysm:ancient_remnant_cutscene",
            "cinematiccataclysm:ignis_cutscene",
            "cinematiccataclysm:leviathan_cutscene",
            "cinematiccataclysm:maledictus_cutscene",
            "cinematiccataclysm:scylla_cutscene",
            "create:carriage_contraption",
            "create:contraption",
            "create:gantry_contraption",
            "create:stationary_contraption",
            "createbigcannons:cannon_carriage",
            "createbigcannons:pitch_contraption",
            "drg_flares:drg_flare",
            "drg_flares:drg_flares",
            "minecraft:acacia_boat",
            "minecraft:acacia_chest_boat",
            "minecraft:bamboo_chest_raft",
            "minecraft:bamboo_raft",
            "minecraft:birch_boat",
            "minecraft:birch_chest_boat",
            "minecraft:block_display",
            "minecraft:boat",
            "minecraft:cherry_boat",
            "minecraft:cherry_chest_boat",
            "minecraft:dark_oak_boat",
            "minecraft:dark_oak_chest_boat",
            "minecraft:firework_rocket",
            "minecraft:item_display",
            "minecraft:jungle_boat",
            "minecraft:jungle_chest_boat",
            "minecraft:mangrove_boat",
            "minecraft:mangrove_chest_boat",
            "minecraft:oak_boat",
            "minecraft:oak_chest_boat",
            "minecraft:pale_oak_boat",
            "minecraft:pale_oak_chest_boat",
            "minecraft:spruce_boat",
            "minecraft:spruce_chest_boat",
            "minecraft:text_display",
            "minecraft:shulker",
            "minecraft:warden",
            "mts:builder_existing",
            "mts:builder_rendering",
            "mts:builder_seat",
            "voidscape:corrupted_pawn"
    );

    private final ThreadPoolExecutor workers;
    private final VisibilityViewCacheSet<Integer> entityQueries;
    private final VisibilityViewCacheSet<Long> blockEntityQueries;

    private final CopyOnWriteArrayList<Predicate<Entity>> entityWhitelistPredicates =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Predicate<BlockEntity>> blockEntityWhitelistPredicates =
            new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Function<BlockEntity, AABB>> blockEntityBounds =
            new CopyOnWriteArrayList<>();

    private final AtomicInteger bypassDepth = new AtomicInteger();
    private final AtomicLong entityChecks = new AtomicLong();
    private final AtomicLong entitiesCulled = new AtomicLong();
    private final AtomicLong blockEntityChecks = new AtomicLong();
    private final AtomicLong blockEntitiesCulled = new AtomicLong();
    private final AtomicLong blockEntityStatesExtracted = new AtomicLong();
    private final AtomicLong tickedEntities = new AtomicLong();
    private final AtomicLong skippedEntityTicks = new AtomicLong();
    private long rejectedJobBaseline;

    private volatile AABB disableTickCullingBox;

    // Render-owner state. The snapshot is published volatile after construction and never mutated.
    private ClientLevel builtLevel;
    private OcclusionWorld worldSnapshot = OcclusionWorld.EMPTY;
    private long snapshotGeneration;
    private long builtContentRevision = -1L;
    private int builtChunkX = Integer.MIN_VALUE;
    private int builtChunkZ = Integer.MIN_VALUE;
    private boolean snapshotBuilt;

    private Vec3 preparedCameraPos;
    private AABB preparedCameraCell;
    private Frustum preparedFrustum;
    private float preparedTickDelta;

    private final java.util.IdentityHashMap<EntityType<?>, Boolean> entityTypeWhitelistCache =
            new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<BlockEntityType<?>, Boolean> blockEntityTypeWhitelistCache =
            new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<EntityType<?>, Boolean> tickWhitelistCache =
            new java.util.IdentityHashMap<>();
    private static final int MAX_CACHED_UNIT_BOUNDS = 8_192;
    private final Long2ObjectOpenHashMap<AABB> unitBlockBounds = new Long2ObjectOpenHashMap<>();

    private WorldVisibilityService() {
        int available = Runtime.getRuntime().availableProcessors();
        int threadCount = Math.max(1, Math.min(2, available - 1));
        AtomicInteger threadIds = new AtomicInteger();
        this.workers = new ThreadPoolExecutor(
                threadCount, threadCount, 30L, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(JOB_QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable,
                            "Combatant-Visibility-" + threadIds.incrementAndGet());
                    thread.setDaemon(true);
                    thread.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
        this.workers.allowCoreThreadTimeOut(true);
        this.entityQueries = new VisibilityViewCacheSet<>(this::submitJob);
        this.blockEntityQueries = new VisibilityViewCacheSet<>(this::submitJob);
    }

    public static WorldVisibilityService get() {
        return INSTANCE;
    }

    /** Marks block/chunk content as changed; existing cull states become stale until rebuilt. */
    public static void invalidateWorldContent() {
        CONTENT_REVISION.incrementAndGet();
    }

    /** Used by the section-change hook before any client observation binding exists. */
    public static long contentRevision() {
        return CONTENT_REVISION.get();
    }

    /** Opens an owner-scoped render bypass for custom passes that intentionally draw occluded objects. */
    public RenderBypass bypassRendering() {
        bypassDepth.incrementAndGet();
        return new RenderBypass();
    }

    public boolean isRenderBypass() {
        return bypassDepth.get() > 0;
    }

    public final class RenderBypass implements AutoCloseable {
        private boolean closed;

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            int remaining = bypassDepth.decrementAndGet();
            if (remaining < 0) bypassDepth.set(0);
        }
    }

    public Registration addEntityWhitelist(Predicate<Entity> predicate) {
        if (predicate == null) throw new IllegalArgumentException("entity whitelist predicate is required");
        entityWhitelistPredicates.add(predicate);
        return () -> entityWhitelistPredicates.remove(predicate);
    }

    public Registration addBlockEntityWhitelist(Predicate<BlockEntity> predicate) {
        if (predicate == null) throw new IllegalArgumentException("block entity whitelist predicate is required");
        blockEntityWhitelistPredicates.add(predicate);
        return () -> blockEntityWhitelistPredicates.remove(predicate);
    }

    /** Supplies a render bounding box for block entities whose visuals extend past their own block. */
    public Registration registerBlockEntityBounds(Function<BlockEntity, AABB> provider) {
        if (provider == null) throw new IllegalArgumentException("block entity bounds provider is required");
        blockEntityBounds.add(provider);
        return () -> blockEntityBounds.remove(provider);
    }

    public void forceVisible(Entity entity) {
        forceVisible(entity, VisibilityCullingPolicy.FORCE_VISIBLE_DURATION_MS);
    }

    public void forceVisible(Entity entity, long durationMillis) {
        if (!(entity instanceof IVisibilityState state)) return;
        state.combatant$forceVisibleFor(Math.max(0L, durationMillis));
        state.combatant$setPrimaryViewCulled(false);
    }

    public void forceVisible(BlockEntity blockEntity) {
        forceVisible(blockEntity, VisibilityCullingPolicy.FORCE_VISIBLE_DURATION_MS);
    }

    public void forceVisible(BlockEntity blockEntity, long durationMillis) {
        if (!(blockEntity instanceof IVisibilityState state)) return;
        state.combatant$forceVisibleFor(Math.max(0L, durationMillis));
        state.combatant$setPrimaryViewCulled(false);
    }

    public void setDisableTickCullingBox(AABB box) {
        this.disableTickCullingBox = box;
    }

    public AABB getDisableTickCullingBox() {
        return disableTickCullingBox;
    }

    public Registration setDisableTickCullingBoxScoped(AABB box) {
        AABB previous = this.disableTickCullingBox;
        this.disableTickCullingBox = box;
        return () -> this.disableTickCullingBox = previous;
    }

    /** Starts a render frame's diagnostic counters. Render thread only. */
    public void beginRenderFrame() {
        entityChecks.set(0L);
        entitiesCulled.set(0L);
        blockEntityChecks.set(0L);
        blockEntitiesCulled.set(0L);
        blockEntityStatesExtracted.set(0L);
        rejectedJobBaseline = totalRejectedJobs();
    }

    /** Starts a client entity tick's diagnostic counters. Client thread only. */
    public void beginEntityTick() {
        tickedEntities.set(0L);
        skippedEntityTicks.set(0L);
    }

    /** Rebuilds the world snapshot for the current frame and camera. Render/client thread only. */
    public void prepare(Minecraft minecraft, Camera camera, float tickDelta) {
        this.preparedTickDelta = tickDelta;
        if (minecraft == null || minecraft.level == null || camera == null) {
            this.preparedCameraPos = null;
            this.preparedCameraCell = null;
            this.preparedFrustum = null;
            if (builtLevel != null) resetWorldState(null);
            return;
        }
        ClientLevel level = minecraft.level;
        Vec3 cameraPos = camera.position();
        if (!finite(cameraPos)) {
            this.preparedCameraPos = null;
            this.preparedCameraCell = null;
            this.preparedFrustum = null;
            return;
        }
        if (builtLevel != level) resetWorldState(level);
        this.preparedCameraPos = cameraPos;
        this.preparedCameraCell = VisibilityCullingPolicy.cameraCell(cameraPos);
        try {
            this.preparedFrustum = camera.getCullFrustum();
        } catch (RuntimeException failure) {
            this.preparedFrustum = null;
        }

        long revision = CONTENT_REVISION.get();
        int chunkX = Math.floorDiv((int) Math.floor(cameraPos.x), 16);
        int chunkZ = Math.floorDiv((int) Math.floor(cameraPos.z), 16);
        boolean needsRebuild = !snapshotBuilt
                || builtContentRevision != revision
                || builtChunkX != chunkX || builtChunkZ != chunkZ;
        if (!needsRebuild) return;
        rebuildSnapshot(level, chunkX, chunkZ, revision);
    }

    private void ensurePrepared(Minecraft minecraft, float tickDelta) {
        if (minecraft == null || minecraft.level == null) return;
        Camera camera = minecraft.gameRenderer != null ? minecraft.gameRenderer.mainCamera() : null;
        if (camera == null || !camera.isInitialized()) return;
        Vec3 position = camera.position();
        if (builtLevel == minecraft.level && snapshotBuilt && finite(position)
                && preparedCameraPos != null && preparedCameraPos.equals(position)
                && builtContentRevision == CONTENT_REVISION.get()) {
            return;
        }
        prepare(minecraft, camera, tickDelta);
    }

    private void resetWorldState(ClientLevel level) {
        this.builtLevel = level;
        this.worldSnapshot = OcclusionWorld.EMPTY;
        this.snapshotGeneration = 0L;
        this.snapshotBuilt = false;
        this.builtContentRevision = -1L;
        this.builtChunkX = Integer.MIN_VALUE;
        this.builtChunkZ = Integer.MIN_VALUE;
        this.preparedFrustum = null;
        this.entityQueries.clear();
        this.blockEntityQueries.clear();
        this.entityTypeWhitelistCache.clear();
        this.blockEntityTypeWhitelistCache.clear();
        this.tickWhitelistCache.clear();
        this.unitBlockBounds.clear();
    }

    private void rebuildSnapshot(ClientLevel level, int centerChunkX, int centerChunkZ, long revision) {
        snapshotBuilt = true;
        builtContentRevision = revision;
        builtChunkX = centerChunkX;
        builtChunkZ = centerChunkZ;
        long nextGeneration = ++snapshotGeneration;
        try {
            Long2ObjectOpenHashMap<OcclusionSection> sections = new Long2ObjectOpenHashMap<>(4096);
            int minSectionY = level.getMinY() >> 4;
            int maxSectionY = (level.getMaxY() - 1) >> 4;
            for (int chunkX = centerChunkX - SNAPSHOT_CHUNK_RADIUS;
                 chunkX <= centerChunkX + SNAPSHOT_CHUNK_RADIUS; chunkX++) {
                for (int chunkZ = centerChunkZ - SNAPSHOT_CHUNK_RADIUS;
                     chunkZ <= centerChunkZ + SNAPSHOT_CHUNK_RADIUS; chunkZ++) {
                    ChunkAccess chunk = level.getChunkSource().getChunk(
                            chunkX, chunkZ, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    LevelChunkSection[] column = chunk.getSections();
                    for (int sectionY = minSectionY; sectionY <= maxSectionY; sectionY++) {
                        int index = level.getSectionIndexFromSectionY(sectionY);
                        LevelChunkSection section = index >= 0 && index < column.length
                                ? column[index] : null;
                        OcclusionSection snapshot = section == null
                                ? OcclusionSection.EMPTY
                                : captureSection(section);
                        sections.put(OcclusionWorld.sectionKey(chunkX, sectionY, chunkZ), snapshot);
                    }
                }
            }
            worldSnapshot = new OcclusionWorld(nextGeneration, sections);
        } catch (RuntimeException failure) {
            worldSnapshot = OcclusionWorld.EMPTY;
            DebugLog.warnOnChange("visibility.snapshot.failure",
                    failure.getClass().getName() + ":" + failure.getMessage(),
                    "[Visibility] chunk snapshot rebuild failed: %s: %s",
                    failure.getClass().getSimpleName(), failure.getMessage());
        }
    }

    private static OcclusionSection captureSection(LevelChunkSection section) {
        if (section.hasOnlyAir()) return OcclusionSection.EMPTY;
        WorldSectionFacts facts = ((SectionFactsOwner) section).combatant$sectionFacts();
        long revision = facts.revision();
        OcclusionSection cached = facts.cachedOcclusion(revision);
        if (cached != null) return cached;
        long[] words = null;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (state.isAir() || !state.isSolidRender()) continue;
                    if (words == null) words = new long[OcclusionSection.CELL_COUNT / Long.SIZE];
                    int bit = OcclusionSection.bitIndex(x, y, z);
                    words[bit >>> 6] |= 1L << (bit & 63);
                }
            }
        }
        OcclusionSection snapshot = words == null ? OcclusionSection.EMPTY : OcclusionSection.of(words);
        facts.storeOcclusion(revision, snapshot);
        return snapshot;
    }

    /**
     * Called from the vanilla entity visibility test before state extraction. It never
     * overrides frustum/section/render-distance rules; it only updates the cull flag that the
     * submit stage and tick culling consume.
     */
    public void observeVanillaEntity(Entity entity, Frustum frustum, float tickDelta) {
        if (!(entity instanceof IVisibilityState state)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) {
            state.combatant$setPrimaryViewCulled(false);
            state.combatant$setPrimaryViewOutOfCamera(false);
            return;
        }
        ensurePrepared(minecraft, tickDelta);
        if (frustum != null) this.preparedFrustum = frustum;
        ClientLevel level = minecraft.level;
        if (entity.level() != level || entity.isRemoved()) {
            state.combatant$setPrimaryViewCulled(false);
            state.combatant$setPrimaryViewOutOfCamera(false);
            return;
        }
        OcclusionWorld world = worldSnapshot;
        long revision = CONTENT_REVISION.get();
        state.combatant$setCullRevision(revision);

        Display display = entity instanceof Display value ? value : null;
        boolean displayUnaffected = display != null && !display.affectedByCulling();
        AABB bounds = entity.getBoundingBox();
        double offsetX = Mth.lerp(tickDelta, entity.xOld, entity.getX()) - entity.getX();
        double offsetY = Mth.lerp(tickDelta, entity.yOld, entity.getY()) - entity.getY();
        double offsetZ = Mth.lerp(tickDelta, entity.zOld, entity.getZ()) - entity.getZ();
        double minX = bounds.minX + offsetX;
        double minY = bounds.minY + offsetY;
        double minZ = bounds.minZ + offsetZ;
        double maxX = bounds.maxX + offsetX;
        double maxY = bounds.maxY + offsetY;
        double maxZ = bounds.maxZ + offsetZ;
        boolean validRenderBox = VisibilityCullingPolicy.validBox(minX, minY, minZ, maxX, maxY, maxZ);
        if (!validRenderBox) {
            minX = bounds.minX;
            minY = bounds.minY;
            minZ = bounds.minZ;
            maxX = bounds.maxX;
            maxY = bounds.maxY;
            maxZ = bounds.maxZ;
            validRenderBox = VisibilityCullingPolicy.validBox(minX, minY, minZ, maxX, maxY, maxZ);
        }
        boolean frustumVisible = displayUnaffected || frustum == null || !validRenderBox
                || FrustumCulling.isVisible(frustum,
                minX - 0.5, minY - 0.5, minZ - 0.5,
                maxX + 0.5, maxY + 0.5, maxZ + 0.5);
        state.combatant$setPrimaryViewOutOfCamera(!frustumVisible);

        if (displayUnaffected || !frustumVisible || world == null || world == OcclusionWorld.EMPTY
                || preparedCameraPos == null || preparedCameraCell == null
                || isRenderBypass() || entityExempt(entity, minecraft, state)) {
            state.combatant$setPrimaryViewCulled(false);
            return;
        }
        AABB box = entityCullingBox(entity);
        if (!VisibilityCullingPolicy.eligibleForOcclusionQuery(
                box, preparedCameraPos, VisibilityCullingPolicy.TRACE_DISTANCE)) {
            state.combatant$setPrimaryViewCulled(false);
            return;
        }
        entityChecks.incrementAndGet();
        OcclusionQueryEngine.VisibilityResult result = entityQueries.cache(VisibilityViewKey.PRIMARY)
                .requestLong(entity.getId(), world, preparedCameraCell, box,
                        VisibilityCullingPolicy.TRACE_DISTANCE);
        boolean culled = result == OcclusionQueryEngine.VisibilityResult.OCCLUDED;
        if (culled) entitiesCulled.incrementAndGet();
        state.combatant$setPrimaryViewCulled(culled);
    }

    private boolean entityExempt(Entity entity, Minecraft minecraft, IVisibilityState state) {
        if (entity == minecraft.player || entity == minecraft.getCameraEntity()) return true;
        if (minecraft.player != null) {
            if (playerRides(entity, minecraft.player)) return true;
            Entity playerVehicle = minecraft.player.getVehicle();
            if (playerVehicle != null && entity.getVehicle() == playerVehicle) {
                return true;
            }
        }
        if (entity.isCurrentlyGlowing()) return true;
        if (entity instanceof Display display && !display.affectedByCulling()) return true;
        if (state.combatant$isForcedVisible()) return true;
        return entityWhitelisted(entity);
    }

    static AABB mergeEntityCullingBounds(AABB bounds,
                                         double startOffsetX, double startOffsetY, double startOffsetZ,
                                         double endOffsetX, double endOffsetY, double endOffsetZ,
                                         Vec3 velocity) {
        // Match the union of the current box with interpolated start/end positions without
        // allocating intermediate moved AABBs.
        boolean hasBounds = false;
        double minX = 0.0, minY = 0.0, minZ = 0.0;
        double maxX = 0.0, maxY = 0.0, maxZ = 0.0;
        for (int pass = 0; pass < 3; pass++) {
            double offsetX = pass == 0 ? 0.0 : pass == 1 ? startOffsetX : endOffsetX;
            double offsetY = pass == 0 ? 0.0 : pass == 1 ? startOffsetY : endOffsetY;
            double offsetZ = pass == 0 ? 0.0 : pass == 1 ? startOffsetZ : endOffsetZ;
            double candidateMinX = bounds.minX + offsetX;
            double candidateMinY = bounds.minY + offsetY;
            double candidateMinZ = bounds.minZ + offsetZ;
            double candidateMaxX = bounds.maxX + offsetX;
            double candidateMaxY = bounds.maxY + offsetY;
            double candidateMaxZ = bounds.maxZ + offsetZ;
            if (!VisibilityCullingPolicy.validBox(candidateMinX, candidateMinY, candidateMinZ,
                    candidateMaxX, candidateMaxY, candidateMaxZ)) continue;
            if (hasBounds) {
                minX = Math.min(minX, candidateMinX);
                minY = Math.min(minY, candidateMinY);
                minZ = Math.min(minZ, candidateMinZ);
                maxX = Math.max(maxX, candidateMaxX);
                maxY = Math.max(maxY, candidateMaxY);
                maxZ = Math.max(maxZ, candidateMaxZ);
            } else {
                minX = candidateMinX;
                minY = candidateMinY;
                minZ = candidateMinZ;
                maxX = candidateMaxX;
                maxY = candidateMaxY;
                maxZ = candidateMaxZ;
                hasBounds = true;
            }
        }
        if (!hasBounds) return null;
        if (velocity != null
                && Double.isFinite(velocity.x) && Double.isFinite(velocity.y) && Double.isFinite(velocity.z)) {
            double addX = clampVelocity(velocity.x * VisibilityCullingPolicy.VELOCITY_LOOKAHEAD_TICKS);
            double addY = clampVelocity(velocity.y * VisibilityCullingPolicy.VELOCITY_LOOKAHEAD_TICKS);
            double addZ = clampVelocity(velocity.z * VisibilityCullingPolicy.VELOCITY_LOOKAHEAD_TICKS);
            minX += Math.min(addX, 0.0);
            minY += Math.min(addY, 0.0);
            minZ += Math.min(addZ, 0.0);
            maxX += Math.max(addX, 0.0);
            maxY += Math.max(addY, 0.0);
            maxZ += Math.max(addZ, 0.0);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static double clampVelocity(double value) {
        return Math.max(-VisibilityCullingPolicy.MAX_VELOCITY_EXPANSION,
                Math.min(VisibilityCullingPolicy.MAX_VELOCITY_EXPANSION, value));
    }

    private static AABB entityCullingBox(Entity entity) {
        double startOffsetX = Mth.lerp(0.0, entity.xOld, entity.getX()) - entity.getX();
        double startOffsetY = Mth.lerp(0.0, entity.yOld, entity.getY()) - entity.getY();
        double startOffsetZ = Mth.lerp(0.0, entity.zOld, entity.getZ()) - entity.getZ();
        double endOffsetX = Mth.lerp(1.0, entity.xOld, entity.getX()) - entity.getX();
        double endOffsetY = Mth.lerp(1.0, entity.yOld, entity.getY()) - entity.getY();
        double endOffsetZ = Mth.lerp(1.0, entity.zOld, entity.getZ()) - entity.getZ();
        return mergeEntityCullingBounds(entity.getBoundingBox(),
                startOffsetX, startOffsetY, startOffsetZ,
                endOffsetX, endOffsetY, endOffsetZ,
                entity.getDeltaMovement());
    }

    /**
     * Decides whether a vanilla block entity state extraction can be skipped. Offscreen
     * renderers (the globally rendered set) are never culled here.
     */
    public boolean shouldSkipBlockEntity(BlockEntity blockEntity, boolean offscreen) {
        if (offscreen || blockEntity == null) return false;
        if (!(blockEntity instanceof IVisibilityState state)) return false;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) return false;
        if (blockEntity.getLevel() != minecraft.level || blockEntity.isRemoved()) return false;
        if (isRenderBypass()) return false;
        ensurePrepared(minecraft, preparedTickDelta);

        long revision = CONTENT_REVISION.get();
        state.combatant$setCullRevision(revision);
        if (state.combatant$isForcedVisible() || blockEntityWhitelisted(blockEntity)) {
            state.combatant$setPrimaryViewCulled(false);
            return false;
        }
        AABB box = blockEntityBounds(blockEntity);
        if (!VisibilityCullingPolicy.validBox(box)) {
            state.combatant$setPrimaryViewCulled(false);
            return false;
        }
        blockEntityChecks.incrementAndGet();
        if (preparedFrustum != null && !FrustumCulling.isVisible(preparedFrustum,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
            blockEntitiesCulled.incrementAndGet();
            state.combatant$setPrimaryViewOutOfCamera(true);
            state.combatant$setPrimaryViewCulled(false);
            return true;
        }
        state.combatant$setPrimaryViewOutOfCamera(false);
        OcclusionWorld world = worldSnapshot;
        if (world == null || world == OcclusionWorld.EMPTY || preparedCameraPos == null
                || preparedCameraCell == null
                || !VisibilityCullingPolicy.eligibleForOcclusionQuery(
                box, preparedCameraPos, VisibilityCullingPolicy.BLOCK_ENTITY_TRACE_DISTANCE)) {
            state.combatant$setPrimaryViewCulled(false);
            return false;
        }
        OcclusionQueryEngine.VisibilityResult result =
                blockEntityQueries.cache(VisibilityViewKey.PRIMARY)
                        .requestLong(blockEntity.getBlockPos().asLong(), world, preparedCameraCell, box,
                                VisibilityCullingPolicy.BLOCK_ENTITY_TRACE_DISTANCE);
        boolean culled = result == OcclusionQueryEngine.VisibilityResult.OCCLUDED;
        if (culled) blockEntitiesCulled.incrementAndGet();
        state.combatant$setPrimaryViewCulled(culled);
        return culled;
    }

    public void countBlockEntityStateExtracted() {
        blockEntityStatesExtracted.incrementAndGet();
    }

    AABB blockEntityBounds(BlockEntity blockEntity) {
        for (int index = 0; index < blockEntityBounds.size(); index++) {
            try {
                AABB provided = blockEntityBounds.get(index).apply(blockEntity);
                if (VisibilityCullingPolicy.validBox(provided)) return provided;
            } catch (RuntimeException failure) {
                DebugLog.warnOnChange("visibility.block_entity.bounds",
                        failure.getClass().getName() + ":" + failure.getMessage(),
                        "[Visibility] block entity bounds provider failed: %s: %s",
                        failure.getClass().getSimpleName(), failure.getMessage());
            }
        }
        BlockPos pos = blockEntity.getBlockPos();
        long key = pos.asLong();
        AABB cached = unitBlockBounds.get(key);
        if (cached != null) return cached;
        AABB box = new AABB(pos);
        if (unitBlockBounds.size() < MAX_CACHED_UNIT_BOUNDS) unitBlockBounds.put(key, box);
        return box;
    }

    /** Returns true when tick culling should skip this entity for the current client tick. */
    public boolean shouldSkipEntityTick(Entity entity) {
        if (entity == null || entity.isRemoved() || !(entity instanceof IVisibilityState state)) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null || minecraft.player == null
                || entity.level() != minecraft.level) {
            return false;
        }
        boolean localPlayer = entity == minecraft.player;
        boolean cameraEntity = entity == minecraft.getCameraEntity();
        boolean hasPassengers = !entity.getPassengers().isEmpty();
        if (localPlayer || cameraEntity || hasPassengers || isRenderBypass()) {
            tickedEntities.incrementAndGet();
            return false;
        }
        if (state.combatant$getCullRevision() != CONTENT_REVISION.get()) {
            tickedEntities.incrementAndGet();
            return false;
        }
        boolean culledOrOut = state.combatant$isPrimaryViewCulled() || state.combatant$isPrimaryViewOutOfCamera();
        if (!culledOrOut) {
            tickedEntities.incrementAndGet();
            return false;
        }
        Entity playerVehicle = minecraft.player.getVehicle();
        boolean sharingPlayerVehicle = playerRides(entity, minecraft.player)
                || playerVehicle != null && entity.getVehicle() == playerVehicle;
        AABB box = VisibilityCullingPolicy.validBox(entity.getBoundingBox())
                ? entity.getBoundingBox() : null;
        AABB disabled = disableTickCullingBox;
        boolean insideDisabled = disabled != null && box != null && box.intersects(disabled);
        boolean whitelisted = tickWhitelisted(entity) || entityWhitelisted(entity);
        boolean immune = VisibilityCullingPolicy.immuneToTickCulling(
                isRenderBypass(), localPlayer, cameraEntity, sharingPlayerVehicle,
                hasPassengers, whitelisted, state.combatant$isForcedVisible(),
                entity.isCurrentlyGlowing(), insideDisabled, true);
        if (immune) {
            tickedEntities.incrementAndGet();
            return false;
        }
        skippedEntityTicks.incrementAndGet();
        return true;
    }

    /** Minimal client-side tick for a culled entity while its full tick is skipped. */
    public void minimalEntityTick(Entity entity) {
        if (entity == null) return;
        entity.commonTick();
        if (entity instanceof LivingEntity living) {
            ((IVisibilityLivingAccess) living).combatant$tickEffectsForCulledEntity();
            if (living.hurtTime > 0) living.hurtTime--;
        }
    }

    /** Synchronous conservative query used by Combatant-owned world rendering. */
    public boolean isBoxVisibleFrom(Vec3 viewer, AABB box) {
        if (viewer == null || !VisibilityCullingPolicy.validBox(box)) return true;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) return true;
        ensurePrepared(minecraft, minecraft.getDeltaTracker() != null
                ? minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true) : 0.0f);
        if (isRenderBypass()) return true;
        OcclusionWorld world = worldSnapshot;
        if (world == null || world == OcclusionWorld.EMPTY) return true;
        return OcclusionQueryEngine.evaluateFromPoint(
                world, viewer.x, viewer.y, viewer.z, box, 0.0)
                != OcclusionQueryEngine.VisibilityResult.OCCLUDED;
    }

    /** Synchronous entity occlusion query for explicit Combatant-owned render queries. */
    public boolean isEntityBoxVisibleFrom(Vec3 viewer, Entity entity, float tickDelta) {
        if (entity == null || viewer == null) return true;
        AABB box = entityCullingBox(entity);
        return !VisibilityCullingPolicy.validBox(box) || isBoxVisibleFrom(viewer, box);
    }

    /**
     * Returns true when an extracted entity render state must be skipped at the vanilla submit
     * stage. Custom passes wrap their submission in {@link #bypassRendering()} to include all
     * extracted states.
     */
    public boolean shouldCullRenderState(Object renderState) {
        if (renderState == null || isRenderBypass()) return false;
        if (!(renderState instanceof combatant.client.mixininterface.IVisibilityRenderState state)) {
            return false;
        }
        boolean culled = state.combatant$isPrimaryViewCulled();
        return culled;
    }

    public WorldVisibilityStatsSnapshot statsSnapshot() {
        OcclusionWorld world = worldSnapshot;
        long rejectedJobs = totalRejectedJobs();
        return new WorldVisibilityStatsSnapshot(
                entityChecks.get(),
                entitiesCulled.get(),
                blockEntityChecks.get(),
                blockEntitiesCulled.get(),
                blockEntityStatesExtracted.get(),
                tickedEntities.get(),
                skippedEntityTicks.get(),
                workers.getQueue().size() + workers.getActiveCount(),
                (int) Math.max(0L, rejectedJobs - rejectedJobBaseline),
                world != null ? world.generation() : 0L,
                world != null ? world.sectionCount() : 0,
                world != null && world != OcclusionWorld.EMPTY
        );
    }

    private long totalRejectedJobs() {
        return entityQueries.jobsRejected() + blockEntityQueries.jobsRejected();
    }

    public void shutdown() {
        workers.shutdownNow();
        entityQueries.clear();
        blockEntityQueries.clear();
        resetWorldState(null);
    }

    private boolean submitJob(Runnable task) {
        if (workers.isShutdown() || workers.getQueue().remainingCapacity() == 0) return false;
        try {
            workers.execute(task);
            return true;
        } catch (RejectedExecutionException rejected) {
            return false;
        }
    }

    private boolean entityWhitelisted(Entity entity) {
        EntityType<?> type = entity.getType();
        if (type == null) return false;
        Boolean cached = entityTypeWhitelistCache.get(type);
        if (cached == null) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            cached = id != null && DEFAULT_ENTITY_WHITELIST.contains(id.toString());
            entityTypeWhitelistCache.put(type, cached);
        }
        if (cached) return true;
        for (int index = 0; index < entityWhitelistPredicates.size(); index++) {
            try {
                if (entityWhitelistPredicates.get(index).test(entity)) return true;
            } catch (RuntimeException failure) {
                DebugLog.warnOnChange("visibility.entity.whitelist",
                        failure.getClass().getName() + ":" + failure.getMessage(),
                        "[Visibility] entity whitelist predicate failed: %s", failure.getMessage());
            }
        }
        return false;
    }

    private boolean tickWhitelisted(Entity entity) {
        EntityType<?> type = entity.getType();
        if (type == null) return false;
        Boolean cached = tickWhitelistCache.get(type);
        if (cached == null) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            cached = id != null && DEFAULT_TICK_WHITELIST.contains(id.toString());
            tickWhitelistCache.put(type, cached);
        }
        if (cached) return true;
        for (int index = 0; index < entityWhitelistPredicates.size(); index++) {
            try {
                if (entityWhitelistPredicates.get(index).test(entity)) return true;
            } catch (RuntimeException failure) {
                DebugLog.warnOnChange("visibility.tick.whitelist",
                        failure.getClass().getName() + ":" + failure.getMessage(),
                        "[Visibility] tick whitelist predicate failed: %s", failure.getMessage());
            }
        }
        return false;
    }

    private boolean blockEntityWhitelisted(BlockEntity blockEntity) {
        BlockEntityType<?> type = blockEntity.getType();
        if (type == null) return false;
        Boolean cached = blockEntityTypeWhitelistCache.get(type);
        if (cached == null) {
            Identifier id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type);
            cached = id != null && DEFAULT_BLOCK_ENTITY_WHITELIST.contains(id.toString());
            blockEntityTypeWhitelistCache.put(type, cached);
        }
        if (cached) return true;
        for (int index = 0; index < blockEntityWhitelistPredicates.size(); index++) {
            try {
                if (blockEntityWhitelistPredicates.get(index).test(blockEntity)) return true;
            } catch (RuntimeException failure) {
                DebugLog.warnOnChange("visibility.block_entity.whitelist",
                        failure.getClass().getName() + ":" + failure.getMessage(),
                        "[Visibility] block entity whitelist predicate failed: %s", failure.getMessage());
            }
        }
        return false;
    }

    private static boolean finite(Vec3 vector) {
        return vector != null && Double.isFinite(vector.x) && Double.isFinite(vector.y)
                && Double.isFinite(vector.z);
    }

    private static boolean playerRides(Entity entity, Entity player) {
        Entity vehicle = player.getVehicle();
        for (int depth = 0; vehicle != null && depth < 32; depth++, vehicle = vehicle.getVehicle()) {
            if (vehicle == entity) return true;
        }
        return false;
    }

    public interface Registration extends AutoCloseable {
        @Override
        void close();
    }
}
