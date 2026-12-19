/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.RhiCapabilities;
import combatant.client.render.engine.rhi.RhiStats;
import combatant.client.render.engine.uniform.MeshBuilder;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Render-thread dynamic mesh allocator backed by shared Blaze3D vertex/index buffers.
 *
 * <p>Each upload reserves byte ranges within an arena. Index values stay mesh-local
 * (INT indices); the draw handle selects the arena-relative base vertex and first
 * index. Callers borrow the ranges for the current frame only and must flush pending
 * mapped or staged writes before recording a draw that consumes them.
 *
 * <p>Persistent arenas are allocated lazily. Used arenas are reclaimed only after
 * their frame fence completes. If no reusable arena fits, the backend grows the persistent ring up
 * to its configured count or creates a spill arena. Spill buffers are destroyed
 * after reclamation rather than retained. There is no separate per-mesh buffer fallback.
 * The persistent-mapping capability is sampled when the first arena is created and
 * retained for this backend lifetime; it does not imply runtime device migration.
 */
public final class Blaze3dDynamicMeshBackend implements DynamicMeshBackend {
    /** Configured per-arena vertex capacity in bytes, used for persistent arenas and as a spill minimum. */
    private static final int DEFAULT_VERTEX_ARENA_BYTES = Integer.getInteger("combatant.rhi.vertexArenaBytes", 32 * 1024 * 1024);
    /** Configured per-arena index capacity in bytes, used for persistent arenas and as a spill minimum. */
    private static final int DEFAULT_INDEX_ARENA_BYTES = Integer.getInteger("combatant.rhi.indexArenaBytes", 8 * 1024 * 1024);
    /** Configured persistent arena count; the effective limit is at least two. Does not limit spills. */
    private static final int DEFAULT_PERSISTENT_ARENAS = Integer.getInteger("combatant.rhi.meshArenas", 3);

    private final RhiStats stats;
    private final RenderResourceManager resources;
    private final Supplier<Blaze3dFrameFence> frameFenceFactory;
    private final List<Blaze3dMeshArena> persistentArenas = new ArrayList<>();
    private final List<Blaze3dMeshArena> retiredArenas = new ArrayList<>();
    private final List<Blaze3dMeshArena> activeArenas = new ArrayList<>();

    private Blaze3dMeshArena currentArena;
    private long frameId;
    private boolean frameOpen;
    private int spillArenaSequence;
    private boolean persistentArenasCreated;
    private boolean persistentMappedWritesResolved;
    private boolean persistentMappedWrites;
    private int persistentArenaSequence;

    /**
     * Creates a lazy backend bound to the owning render resource lifecycle.
     * The presentation fence is created through the active device's command encoder.
     *
     * @param stats shared non-null RHI counters
     * @param resources non-null manager whose pending frame resources share the fence
     */
    public Blaze3dDynamicMeshBackend(RhiStats stats, RenderResourceManager resources) {
        this(stats, resources, () -> new Blaze3dFrameFence(
                RenderSystem.getDevice().createCommandEncoder().createFence()));
    }

    /**
     * Supplies a fence factory separately for the frame retirement boundary.
     * @param stats shared non-null RHI counters
     * @param resources non-null frame resource manager
     * @param frameFenceFactory non-null factory returning a live fence with one owned
     *                          reference covering the arenas and pending resources
     */
    Blaze3dDynamicMeshBackend(RhiStats stats, RenderResourceManager resources,
                             Supplier<Blaze3dFrameFence> frameFenceFactory) {
        this.stats = Objects.requireNonNull(stats);
        this.resources = Objects.requireNonNull(resources);
        this.frameFenceFactory = Objects.requireNonNull(frameFenceFactory);
    }

    /** Rounds a capacity up to a power-of-two byte multiple; the caller must keep the sum in int range. */
    private static int align(int value, int alignment) {
        return (value + alignment - 1) & -alignment;
    }

    /**
     * A persistent arena selected for the next allocation.
     * @param arena idle or newly created arena admitted to the current frame
     * @param reused whether it came from the existing persistent list
     */
    private record ArenaSelection(Blaze3dMeshArena arena, boolean reused) {
    }

    /**
     * {@inheritDoc}
     * <p>A failed write or draw-handle validation after arena reservation does not
     * roll back its cursors. The reserved ranges remain occupied until retirement.
     * The returned handle is not proof that its pending writes have been flushed.
     */
    @Override
    public GpuMeshHandle upload(MeshBuilder mesh) {
        {
            if (mesh == null || mesh.getIndicesCount() <= 0) {
                throw new IllegalArgumentException("Cannot upload empty mesh");
            }
            if (mesh.isBuilding()) {
                mesh.end();
            }

            mesh.validateComplete("dynamic mesh upload");
            int vertexBytes = mesh.getVertexBytes();
            int indexBytes = mesh.getIndexBytes();
            int vertexStride = mesh.getVertexStride();
            if (vertexBytes <= 0 || indexBytes <= 0 || vertexStride <= 0) {
                throw new IllegalArgumentException("Cannot upload mesh with invalid vertex/index payload: vertexBytes="
                        + vertexBytes + ", indexBytes=" + indexBytes + ", vertexStride=" + vertexStride);
            }
            if (vertexBytes % vertexStride != 0) {
                throw new IllegalStateException("Cannot upload mesh whose vertex payload is not stride-aligned: vertexBytes="
                        + vertexBytes + ", vertexStride=" + vertexStride);
            }

            ensurePersistentArenas();
            Blaze3dMeshArena arena = selectArena(vertexBytes, indexBytes, vertexStride);
            Blaze3dMeshAllocation allocation = arena.allocate(vertexBytes, indexBytes, vertexStride);
            allocation.write(mesh);
            stats.meshUpload(vertexBytes, indexBytes);
            stats.dynamicArenaAllocation(vertexBytes, indexBytes, arena.persistent());
            stats.dynamicArenaUploadPath(vertexBytes + (long) indexBytes, arena.persistentMappedWrites());
            GpuMeshHandle handle = allocation.toHandle(mesh);
            handle.validateForDraw("dynamic mesh upload");
            return handle;
        }
    }

    /** Resolves the write path once and creates the first persistent arena on demand. */
    private void ensurePersistentArenas() {
        if (persistentArenasCreated) return;
        if (!persistentMappedWritesResolved) {
            // RhiCapabilities delegates this decision to Mojang DeviceFeatures; do not re-probe GL.
            persistentMappedWrites = RhiCapabilities.current().persistentMapping();
            persistentMappedWritesResolved = true;
        }

        // Do not reserve the entire configured ring up-front. One 32/8 MiB arena is enough for
        // light UI frames; additional persistent arenas are created only after real pressure from
        // capacity/fence overlap proves they are needed. Capacity of each arena remains unchanged
        // until telemetry justifies tuning it separately.
        persistentArenas.add(createPersistentArena());
        persistentArenasCreated = true;
    }

    private int maxPersistentArenas() {
        return Math.max(2, DEFAULT_PERSISTENT_ARENAS);
    }

    private Blaze3dMeshArena createPersistentArena() {
        Blaze3dMeshArena arena = new Blaze3dMeshArena(
                "Combatant RHI Dynamic Mesh Arena #" + persistentArenaSequence++,
                DEFAULT_VERTEX_ARENA_BYTES,
                DEFAULT_INDEX_ARENA_BYTES,
                true,
                persistentMappedWrites,
                stats
        );
        stats.dynamicArenaCreated(1, DEFAULT_VERTEX_ARENA_BYTES, DEFAULT_INDEX_ARENA_BYTES, false);
        return arena;
    }

    /**
     * Selects an arena with room for both payloads and registers a new selection as
     * active before reserving its ranges. The current arena is preferred while it fits.
     *
     * @param vertexBytes vertex payload size in bytes
     * @param indexBytes INT-index payload size in bytes
     * @param vertexStride bytes per vertex
     * @return arena borrowed for the current frame
     */
    private Blaze3dMeshArena selectArena(int vertexBytes, int indexBytes, int vertexStride) {
        if (currentArena != null && currentArena.canAllocate(vertexBytes, indexBytes, vertexStride)) {
            return currentArena;
        }

        ArenaSelection selection = findAvailablePersistentArena(vertexBytes, indexBytes, vertexStride);
        if (selection != null) {
            currentArena = selection.arena();
            markActive(currentArena);
            if (selection.reused()) stats.dynamicArenaReuse();
            return currentArena;
        }

        stats.dynamicArenaBacklog();
        currentArena = createSpillArena(vertexBytes, indexBytes);
        markActive(currentArena);
        return currentArena;
    }

    /**
     * Polls retired arenas without waiting, then selects an inactive compatible arena
     * or grows the persistent ring if the request fits its standard capacities.
     * @return a selection, or {@code null} if a spill is needed
     */
    private ArenaSelection findAvailablePersistentArena(int vertexBytes, int indexBytes, int vertexStride) {
        reclaimRetired(false);
        for (Blaze3dMeshArena arena : persistentArenas) {
            if (activeArenas.contains(arena)) continue;
            if (arena.isRetired()) stats.dynamicFenceCheck();
            if (!arena.canStartFrame()) continue;
            if (!arena.canAllocate(vertexBytes, indexBytes, vertexStride)) continue;
            return new ArenaSelection(arena, true);
        }

        // Grow the persistent ring on demand; oversized meshes use spill arenas.
        if (persistentArenas.size() < maxPersistentArenas()
                && vertexBytes <= DEFAULT_VERTEX_ARENA_BYTES
                && indexBytes <= DEFAULT_INDEX_ARENA_BYTES) {
            Blaze3dMeshArena created = createPersistentArena();
            persistentArenas.add(created);
            return new ArenaSelection(created, false);
        }
        return null;
    }

    /**
     * Creates a nonpersistent arena with each capacity at least its configured minimum.
     * Larger vertex and index requests are rounded to 1 MiB and 256 KiB respectively.
     * This rounding assumes representable int capacities; it is not device-limit admission.
     */
    private Blaze3dMeshArena createSpillArena(int vertexBytes, int indexBytes) {
        int vertexCapacity = Math.max(DEFAULT_VERTEX_ARENA_BYTES, align(vertexBytes, 1024 * 1024));
        int indexCapacity = Math.max(DEFAULT_INDEX_ARENA_BYTES, align(indexBytes, 256 * 1024));
        Blaze3dMeshArena spill = new Blaze3dMeshArena(
                "Combatant RHI Dynamic Mesh Spill #" + spillArenaSequence++,
                vertexCapacity,
                indexCapacity,
                false,
                persistentMappedWrites,
                stats
        );
        stats.dynamicArenaCreated(1, vertexCapacity, indexCapacity, true);
        return spill;
    }

    private void markActive(Blaze3dMeshArena arena) {
        if (!activeArenas.contains(arena)) {
            activeArenas.add(arena);
        }
    }

    @Override
    public void beginFrame(long frameId) {
        DynamicMeshWrites.flushPending();
        // Recover the entire unpresented frame, including frames with no mesh uploads.
        if (frameOpen || !activeArenas.isEmpty()) {
            framePresented();
        }
        this.frameId = frameId;
        frameOpen = true;
        this.currentArena = null;
        this.activeArenas.clear();
        reclaimRetired(false);
    }

    @Override
    public void endSubmission() {
        // Mappings stay open between uploads; make sure nothing is left unflushed at submission end.
        DynamicMeshWrites.flushPending();
    }

    /**
     * {@inheritDoc}
     * <p>Flushes writes before obtaining the shared fence. Active arenas are transferred
     * one at a time, then the pending resource manager work is sealed. This is not a
     * transactional publication: a failure can leave a partially retired active list
     * or a partially sealed resource manager. No GPU wait is issued by this hook.
     */
    @Override
    public void framePresented() {
        DynamicMeshWrites.flushPending();
        boolean retireResources = resources.hasPendingFrameResources();
        if (!activeArenas.isEmpty() || retireResources) {
            Blaze3dFrameFence frameFence = Objects.requireNonNull(frameFenceFactory.get(), "frame fence");
            try {
                for (Blaze3dMeshArena arena : activeArenas) {
                    stats.dynamicArenaFrameUsage(
                            arena.vertexUsedBytes(), arena.vertexCapacity(),
                            arena.indexUsedBytes(), arena.indexCapacity()
                    );
                    arena.retire(frameFence.retain());
                    retiredArenas.add(arena);
                    stats.dynamicArenaRetired();
                }
                activeArenas.clear();
                currentArena = null;
                if (retireResources) resources.sealFrameResources(frameFence);
            } finally {
                frameFence.release();
            }
        }
        frameOpen = false;
        reclaimRetired(true);
    }

    /**
     * Polls each retired arena and keeps incomplete entries in the list. Completed
     * persistent arenas become available again; completed spills are closed after removal.
     * @param countCompleted whether to count successful completion polls in presentation statistics
     */
    private void reclaimRetired(boolean countCompleted) {
        Iterator<Blaze3dMeshArena> it = retiredArenas.iterator();
        while (it.hasNext()) {
            Blaze3dMeshArena arena = it.next();
            stats.dynamicFenceCheck();
            boolean complete = arena.reclaimIfComplete();
            if (!complete) continue;
            it.remove();
            if (countCompleted) stats.dynamicFenceCompleted();
            if (!arena.persistent()) {
                arena.close();
            }
        }
    }

    /** Returns the last logical frame identifier passed to beginFrame, not a GPU fence index. */
    public long frameId() {
        return frameId;
    }

    /**
     * {@inheritDoc}
     * <p>Flushes pending writes before closing the active, retired and persistent lists.
     * Persistent entries can occur in more than one list; the arena guards already
     * closed buffers. A failure aborts the remaining traversal. This method does not
     * quiesce submissions; terminal synchronization belongs to the enclosing RHI.
     */
    @Override
    public void close() {
        DynamicMeshWrites.flushPending();
        for (Blaze3dMeshArena arena : activeArenas) {
            arena.close();
        }
        activeArenas.clear();
        for (Blaze3dMeshArena arena : retiredArenas) {
            arena.close();
        }
        retiredArenas.clear();
        for (Blaze3dMeshArena arena : persistentArenas) {
            arena.close();
        }
        persistentArenas.clear();
        currentArena = null;
        persistentArenasCreated = false;
        persistentMappedWritesResolved = false;
        persistentMappedWrites = false;
        persistentArenaSequence = 0;
        frameOpen = false;
    }
}
