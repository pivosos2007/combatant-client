/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.Map;

/**
 * Owner-thread query cache that moves {@link OcclusionQueryEngine} work onto background
 * workers. The map and per-target bookkeeping are touched only by the owning thread; workers
 * publish their result through a volatile slot on the target state.
 *
 * <p>Until a result for the exact current input arrives, requests fail open (visible). The
 * only reused result is a previously occluded target whose camera cell moved by at most one
 * neighbouring cell while the target box and world snapshot stayed identical; that avoids
 * one-frame flicker while crossing cell borders. Any target, world or cell change beyond
 * that falls back to visible immediately.</p>
 */
public final class OcclusionQueryCache<K> {
    @FunctionalInterface
    public interface JobDispatcher {
        /** Returns false when the job could not be accepted. */
        boolean submit(Runnable task);
    }

    private static final int DEFAULT_MAX_TARGETS = 16_384;

    private static final class TargetState implements Runnable {
        long nextJobId;
        long activeJobId;
        long jobId;
        OcclusionWorld jobWorld;
        AABB jobCameraCell;
        AABB jobBox;
        double jobMaxDistance;
        volatile OcclusionQueryEngine.VisibilityResult jobResult;
        OcclusionWorld resultWorld;
        AABB resultCameraCell;
        AABB resultBox;
        double resultMaxDistance;
        OcclusionQueryEngine.VisibilityResult result;

        @Override
        public void run() {
            jobResult = OcclusionQueryEngine.evaluate(jobWorld, jobCameraCell, jobBox, jobMaxDistance);
        }
    }

    private final Map<K, TargetState> states = new HashMap<>();
    private final Long2ObjectOpenHashMap<TargetState> longStates = new Long2ObjectOpenHashMap<>();
    private final JobDispatcher dispatcher;
    private final int maxTargets;

    private long jobsSubmitted;
    private long jobsCompleted;
    private long jobsRejected;
    private long cacheHits;
    private long staleReuses;

    public OcclusionQueryCache(JobDispatcher dispatcher) {
        this(dispatcher, DEFAULT_MAX_TARGETS);
    }

    public OcclusionQueryCache(JobDispatcher dispatcher, int maxTargets) {
        if (dispatcher == null) throw new IllegalArgumentException("job dispatcher is required");
        if (maxTargets < 1) throw new IllegalArgumentException("target limit must be positive");
        this.dispatcher = dispatcher;
        this.maxTargets = maxTargets;
    }

    public OcclusionQueryEngine.VisibilityResult request(K key, OcclusionQueryInput input) {
        if (key == null || input == null) return OcclusionQueryEngine.VisibilityResult.UNKNOWN;
        return request(key, input.world(), input.cameraCell(), input.box(), input.maxDistance());
    }

    /**
     * Field-input request used on per-frame visibility checks; hit and in-flight paths do not
     * allocate an {@link OcclusionQueryInput} record. The supplied bounds and world are retained
     * only when a background job is actually submitted.
     */
    public OcclusionQueryEngine.VisibilityResult request(K key,
                                                         OcclusionWorld world,
                                                         AABB cameraCell,
                                                         AABB box,
                                                         double maxDistance) {
        if (key == null) return OcclusionQueryEngine.VisibilityResult.UNKNOWN;
        validateFields(world, cameraCell, box);
        TargetState state = states.get(key);
        if (state == null) {
            ensureCapacity();
            state = new TargetState();
            states.put(key, state);
        }
        return requestState(state, world, cameraCell, box, maxDistance);
    }

    /**
     * Primitive-key request used by entity/block-entity visibility paths so numeric target keys
     * do not box on every per-frame lookup.
     */
    public OcclusionQueryEngine.VisibilityResult requestLong(long key,
                                                             OcclusionWorld world,
                                                             AABB cameraCell,
                                                             AABB box,
                                                             double maxDistance) {
        validateFields(world, cameraCell, box);
        TargetState state = longStates.get(key);
        if (state == null) {
            ensureCapacity();
            state = new TargetState();
            longStates.put(key, state);
        }
        return requestState(state, world, cameraCell, box, maxDistance);
    }

    private static void validateFields(OcclusionWorld world, AABB cameraCell, AABB box) {
        if (world == null) throw new IllegalArgumentException("world snapshot is required");
        if (cameraCell == null) throw new IllegalArgumentException("camera cell is required");
        if (box == null) throw new IllegalArgumentException("target bounds are required");
    }

    private void ensureCapacity() {
        if (states.size() + longStates.size() < maxTargets) return;
        states.clear();
        longStates.clear();
    }

    private OcclusionQueryEngine.VisibilityResult requestState(TargetState state,
                                                               OcclusionWorld world,
                                                               AABB cameraCell,
                                                               AABB box,
                                                               double maxDistance) {
        if (state.activeJobId != 0L) {
            OcclusionQueryEngine.VisibilityResult pending = state.jobResult;
            if (pending != null && state.jobId == state.activeJobId) {
                state.activeJobId = 0L;
                state.resultWorld = state.jobWorld;
                state.resultCameraCell = state.jobCameraCell;
                state.resultBox = state.jobBox;
                state.resultMaxDistance = state.jobMaxDistance;
                state.result = pending;
                jobsCompleted++;
            }
        }

        if (state.resultWorld != null
                && sameQuery(state.resultWorld, state.resultCameraCell, state.resultBox,
                state.resultMaxDistance, world, cameraCell, box, maxDistance)) {
            cacheHits++;
            return state.result;
        }

        if (state.activeJobId == 0L) {
            long jobId = ++state.nextJobId;
            state.activeJobId = jobId;
            state.jobId = jobId;
            state.jobWorld = world;
            state.jobCameraCell = cameraCell;
            state.jobBox = box;
            state.jobMaxDistance = maxDistance;
            state.jobResult = null;
            boolean accepted = dispatcher.submit(state);
            if (accepted) {
                jobsSubmitted++;
            } else {
                state.activeJobId = 0L;
                jobsRejected++;
            }
        }

        return fallback(state, world, cameraCell, box);
    }

    /** Drops all cached results and in-flight bookkeeping; late worker writes are ignored. */
    public void clear() {
        states.clear();
        longStates.clear();
    }

    public int size() {
        return states.size() + longStates.size();
    }

    public boolean isInFlight(K key) {
        TargetState state = states.get(key);
        return state != null && state.activeJobId != 0L;
    }

    public boolean isInFlightLong(long key) {
        TargetState state = longStates.get(key);
        return state != null && state.activeJobId != 0L;
    }

    public long jobsSubmitted() { return jobsSubmitted; }
    public long jobsCompleted() { return jobsCompleted; }
    public long jobsRejected() { return jobsRejected; }
    public long cacheHits() { return cacheHits; }
    public long staleReuses() { return staleReuses; }

    private static boolean sameQuery(OcclusionWorld firstWorld, AABB firstCameraCell, AABB firstBox,
                                     double firstMaxDistance, OcclusionWorld world, AABB cameraCell,
                                     AABB box, double maxDistance) {
        return firstWorld == world
                && firstCameraCell.equals(cameraCell)
                && firstBox.equals(box)
                && Double.compare(firstMaxDistance, maxDistance) == 0;
    }

    private OcclusionQueryEngine.VisibilityResult fallback(TargetState state,
                                                           OcclusionWorld world,
                                                           AABB cameraCell,
                                                           AABB box) {
        if (state.result == null || state.resultWorld == null) {
            return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        }
        if (state.result == OcclusionQueryEngine.VisibilityResult.VISIBLE) {
            return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        }
        if (state.result != OcclusionQueryEngine.VisibilityResult.OCCLUDED) {
            return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        }
        if (state.resultWorld != world) return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        if (!state.resultBox.equals(box)) return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        if (!adjacentCameraCells(state.resultCameraCell, cameraCell)) {
            return OcclusionQueryEngine.VisibilityResult.VISIBLE;
        }
        staleReuses++;
        return OcclusionQueryEngine.VisibilityResult.OCCLUDED;
    }

    private static boolean adjacentCameraCells(AABB previous, AABB current) {
        double sizeX = previous.maxX - previous.minX;
        double sizeY = previous.maxY - previous.minY;
        double sizeZ = previous.maxZ - previous.minZ;
        if (Math.abs(sizeX - (current.maxX - current.minX)) > 1.0e-6
                || Math.abs(sizeY - (current.maxY - current.minY)) > 1.0e-6
                || Math.abs(sizeZ - (current.maxZ - current.minZ)) > 1.0e-6) {
            return false;
        }
        double tolerance = 1.0e-6;
        return Math.abs(previous.minX - current.minX) <= sizeX + tolerance
                && Math.abs(previous.minY - current.minY) <= sizeY + tolerance
                && Math.abs(previous.minZ - current.minZ) <= sizeZ + tolerance;
    }
}
