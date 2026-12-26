/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.SceneDrawClass;
import combatant.client.render.engine.scene.lod.SceneLodProfile;
import combatant.client.render.engine.scene.lod.SceneLodResolver;
import combatant.client.render.engine.scene.spatial.SceneSpatialRecord;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.visibility.SceneViewContext;
import combatant.client.render.engine.scene.visibility.SceneVisibilityMode;
import combatant.client.render.engine.scene.visibility.SceneVisibilityService;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;

/**
 * Render-thread-owned registry of world instances and their frame-history state.
 * Delegates spatial membership and visibility to paired scene services. The registry owns
 * instance lifetime, not the asset data or GPU resources referenced by instances. Traversal
 * operates on live records; callbacks must not mutate membership or re-enter traversal.
 */
public final class SceneInstanceRegistry {
    private static final SceneLodProfile SINGLE_LOD = new SceneLodProfile(new float[0], 0.10f);

    private final SceneSpatialRegistry spatial;
    private final SceneVisibilityService visibility;
    private final Long2ObjectOpenHashMap<SceneAssetInstance<?>> instances = new Long2ObjectOpenHashMap<>();
    private final SceneLodResolver.Scratch lodScratch = new SceneLodResolver.Scratch();

    private long nextInstanceId = 1L;
    private long frameId = Long.MIN_VALUE;
    private Object worldIdentity;
    private boolean frameOpen;
    private long visibleVisits;
    private long lodChanges;
    private long transformUpdates;
    private long spatialUpdates;
    private long discontinuities;

    /**
     * Creates a registry using shared spatial and visibility services. The caller must supply
     * a visibility service backed by the same spatial registry; the pairing is not checked.
     *
     * @param spatial non-null spatial registry
     * @param visibility non-null visibility service
     * @throws IllegalArgumentException if either service is null
     */
    public SceneInstanceRegistry(SceneSpatialRegistry spatial, SceneVisibilityService visibility) {
        if (spatial == null) throw new IllegalArgumentException("spatial registry is required");
        if (visibility == null) throw new IllegalArgumentException("visibility service is required");
        this.spatial = spatial;
        this.visibility = visibility;
    }

    /**
     * Switches world ownership when the supplied identity reference differs. Existing instances
     * are closed and the shared spatial registry is switched to the new world. Resets the
     * frame identifier and open flag; counters reset on the next distinct frame opening.
     *
     * @param identity world identity reference, possibly null
     */
    public void beginWorld(Object identity) {
        if (worldIdentity == identity) return;
        clearInstances();
        spatial.beginWorld(identity);
        worldIdentity = identity;
        frameId = Long.MIN_VALUE;
        frameOpen = false;
    }

    /**
     * Opens a frame for a different identifier, resetting counters and advancing instance
     * history. Repeating the current identifier is a no-op even if that frame was ended.
     *
     * @param nextFrameId identifier assigned by the rendering lifecycle
     */
    public void beginFrame(long nextFrameId) {
        if (frameId == nextFrameId) return;
        frameId = nextFrameId;
        frameOpen = true;
        visibleVisits = 0L;
        lodChanges = 0L;
        transformUpdates = 0L;
        spatialUpdates = 0L;
        discontinuities = 0L;
        for (SceneAssetInstance<?> instance : instances.values()) instance.beginFrame(nextFrameId);
    }

    /**
     * Ends the matching frame and clears active spawn and motion-cut flags on live instances.
     * Ordinary between-frame transform updates no longer advance the frame-history matrix.
     *
     * @param completedFrameId frame identifier; a mismatch is ignored
     */
    public void endFrame(long completedFrameId) {
        if (frameId != completedFrameId) return;
        frameOpen = false;
        for (SceneAssetInstance<?> instance : instances.values()) instance.endFrame(completedFrameId);
    }

    /**
     * Creates a live instance, attaches its world bounds to the spatial registry and opens
     * its current frame state if a frame is already open. The asset remains caller-owned.
     *
     * @param <T> asset data type
     * @param asset non-null asset reference
     * @param localBounds finite, non-inverted asset-local bounds
     * @param worldTransform finite local-to-world matrix, copied; null selects identity
     * @param drawClass semantic draw class; null selects CUSTOM
     * @param lodProfile LOD thresholds; null selects one level
     * @return registry-owned live instance; close it to unregister
     * @throws NullPointerException if the asset is null
     * @throws IllegalArgumentException if the transform or bounds are invalid
     */
    public <T> SceneAssetInstance<T> register(T asset,
                                               AABB localBounds,
                                               Matrix4fc worldTransform,
                                               SceneDrawClass drawClass,
                                               SceneLodProfile lodProfile) {
        long id = allocateInstanceId();
        SceneAssetInstance<T> instance = new SceneAssetInstance<>(
                this, id, asset, localBounds, worldTransform, drawClass,
                lodProfile == null ? SINGLE_LOD : lodProfile
        );
        instance.attach(spatial);
        instances.put(id, instance);
        if (frameOpen) instance.beginFrame(frameId);
        return instance;
    }

    /**
     * Registers an instance with CUSTOM classification and a single LOD level.
     *
     * @param <T> asset data type
     * @param asset non-null asset reference
     * @param localBounds finite, non-inverted asset-local bounds
     * @param worldTransform finite local-to-world matrix, or null for identity
     * @return registry-owned live instance
     */
    public <T> SceneAssetInstance<T> register(T asset, AABB localBounds, Matrix4fc worldTransform) {
        return register(asset, localBounds, worldTransform, SceneDrawClass.CUSTOM, SINGLE_LOD);
    }

    /**
     * Visits owned, live candidates surviving the requested visibility filters, opening the
     * view's frame if needed. Does not resolve LOD or publish per-instance visibility state.
     * With SECTION_ONLY, no per-instance frustum or LOD computation is requested.
     *
     * @param view view context; null performs no traversal
     * @param mode requested filters; null selects SECTION_AND_FRUSTUM
     * @param visitor synchronous callback; null performs no traversal
     * @return true if traversal completes or is skipped, false if the visitor stops it
     */
    public boolean visitCandidates(SceneViewContext view,
                                   SceneVisibilityMode mode,
                                   SceneInstanceCandidateVisitor visitor) {
        if (view == null || visitor == null) return true;
        beginFrame(view.frameId());
        return visibility.visitVisible(view, mode, record -> {
            if (!(record.payload() instanceof SceneAssetInstance<?> instance)) return true;
            if (instances.get(instance.instanceId()) != instance || instance.isClosed()) return true;
            return visitor.visit(instance);
        });
    }

    /**
     * Compacts visible owned instances into reusable bounded storage. If the scene exceeds the
     * batch hard cap, false is returned before traversal and callers must keep using the direct
     * traversal fallback so no draw is lost. A null view or batch is a no-op returning false.
     *
     * @param view view context, or null to skip
     * @param mode requested filters; null selects SECTION_AND_FRUSTUM
     * @param batch destination storage prepared on success
     * @return true when the batch contains every visible instance for this traversal
     */
    public boolean compactVisible(SceneViewContext view,
                                  SceneVisibilityMode mode,
                                  SceneVisibleBatch batch) {
        if (view == null || batch == null) return false;
        SceneVisibilityMode effectiveMode = mode == null ? SceneVisibilityMode.SECTION_AND_FRUSTUM : mode;
        if (!batch.prepare(view.frameId(), view.type(), effectiveMode, spatial.worldEpoch(), instances.size())) {
            return false;
        }
        beginFrame(view.frameId());
        boolean completed = visibility.visitVisible(view, effectiveMode, record -> {
            SceneAssetInstance<?> instance = admitVisible(view, record);
            return instance == null || batch.add(instance);
        });
        if (!completed) {
            batch.markOverflow();
            return false;
        }
        return true;
    }

    /**
     * Visits owned, live instances surviving the requested filters, opening the view's frame
     * if needed. Updates LOD, visibility and counters before each callback. These updates
     * remain applied when a callback stops traversal or throws.
     *
     * @param view view context; null performs no traversal
     * @param mode requested filters; null selects SECTION_AND_FRUSTUM
     * @param visitor synchronous callback; null performs no traversal
     * @return true if traversal completes or is skipped, false if the visitor stops it
     */
    public boolean visitVisible(SceneViewContext view,
                                SceneVisibilityMode mode,
                                SceneInstanceVisitor visitor) {
        if (view == null || visitor == null) return true;
        beginFrame(view.frameId());
        return visibility.visitVisible(view, mode, record -> visitSpatialRecord(view, record, visitor));
    }

    /**
     * Visits live instances with the exact draw class without spatial filtering, frame opening
     * or LOD/visibility publication. Order is unspecified.
     *
     * @param drawClass required class; null performs no traversal
     * @param visitor synchronous callback; null performs no traversal
     * @return true if traversal completes or is skipped, false if the visitor stops it
     */
    public boolean visitDrawClass(SceneDrawClass drawClass, SceneInstanceCandidateVisitor visitor) {
        if (drawClass == null || visitor == null) return true;
        for (SceneAssetInstance<?> instance : instances.values()) {
            if (instance == null || instance.isClosed() || instance.drawClass() != drawClass) continue;
            if (!visitor.visit(instance)) return false;
        }
        return true;
    }

    /**
     * Returns the live registered instance, or null if its identifier is absent.
     *
     * @param instanceId registry-local instance identifier
     * @return registered instance reference or null
     */
    public SceneAssetInstance<?> instance(long instanceId) {
        return instances.get(instanceId);
    }

    public boolean contains(long instanceId) {
        return instances.containsKey(instanceId);
    }

    public int size() { return instances.size(); }
    /**
     * Returns the last opened frame identifier, or {@link Long#MIN_VALUE} after initialization or world reset.
     */
    public long frameId() { return frameId; }
    /**
     * Returns the current world identity reference, possibly null.
     */
    public Object worldIdentity() { return worldIdentity; }

    /**
     * Copies current instance counts and accumulated frame counters without running a visibility query.
     *
     * @return immutable snapshot; counters can include work outside an open frame
     */
    public SceneInstanceStatsSnapshot statsSnapshot() {
        return new SceneInstanceStatsSnapshot(
                instances.size(), frameId, visibleVisits, lodChanges,
                transformUpdates, spatialUpdates, discontinuities
        );
    }

    /**
     * Closes all owned instances and resets local world/frame state. Does not clear unrelated
     * spatial records, reset the shared spatial world identity, or reset counters immediately.
     */
    public void clear() {
        clearInstances();
        worldIdentity = null;
        frameId = Long.MIN_VALUE;
        frameOpen = false;
    }

    boolean frameOpen() { return frameOpen; }

    /**
     * Updates the owned spatial registration before the instance publishes a changed transform.
     * Admission failures leave counters unchanged. Index allocation failures are not rolled back.
     *
     * @param instance live registered instance owned by this registry
     * @param bounds candidate world-space bounds
     * @param discontinuity whether the changed transform requests a motion cut
     * @throws IllegalStateException if the instance or its spatial registration is not owned
     * @throws IllegalArgumentException if spatial bounds are rejected
     */
    void updateSpatialBounds(SceneAssetInstance<?> instance, AABB bounds, boolean discontinuity) {
        if (instance == null || instance.isClosed() || instances.get(instance.instanceId()) != instance) {
            throw new IllegalStateException("Scene instance is not registered");
        }
        long handle = instance.spatialHandle();
        SceneSpatialRecord record = spatial.record(handle);
        if (record == null || record.payload() != instance || !spatial.updateBounds(handle, bounds)) {
            throw new IllegalStateException("Scene instance spatial registration is missing");
        }
        transformUpdates++;
        spatialUpdates++;
        if (discontinuity) discontinuities++;
    }

    /**
     * Removes the owned instance by identifier and detaches its spatial membership.
     *
     * @param instance instance from this owner; null is ignored
     */
    void unregister(SceneAssetInstance<?> instance) {
        if (instance == null) return;
        SceneAssetInstance<?> owned = instances.remove(instance.instanceId());
        if (owned == null) {
            // An instance invalidated by world clear may still receive close() from feature code.
            instance.disposeWithoutOwnerCallback(spatial);
            return;
        }
        owned.disposeWithoutOwnerCallback(spatial);
    }

    /**
     * Filters foreign payloads and closed instances, then publishes per-view LOD and
     * visibility for an admitted instance. Rejected records are ignored.
     */
    private SceneAssetInstance<?> admitVisible(SceneViewContext view, SceneSpatialRecord record) {
        if (!(record.payload() instanceof SceneAssetInstance<?> instance)) return null;
        if (instances.get(instance.instanceId()) != instance || instance.isClosed()) return null;

        int previousLod = instance.previousLod(view.type());
        SceneLodResolver.resolve(
                instance.lodProfile(), view, record, previousLod, instance.lodBiasStops(), lodScratch
        );
        instance.markVisible(view.type(), view.frameId(), lodScratch.level(),
                lodScratch.projectedDiameterPixels(), lodScratch.effectiveDiameterPixels());
        visibleVisits++;
        if (lodScratch.changed()) lodChanges++;
        return instance;
    }

    /**
     * Filters foreign payloads and instances, then publishes per-view LOD and visibility before
     * invoking the callback. A rejected record does not stop traversal.
     */
    private boolean visitSpatialRecord(SceneViewContext view,
                                       SceneSpatialRecord record,
                                       SceneInstanceVisitor visitor) {
        SceneAssetInstance<?> instance = admitVisible(view, record);
        if (instance == null) return true;
        return visitor.visit(instance, instance.viewState(view.type()));
    }

    /**
     * Removes registry entries before disposing their instances, avoiding callbacks into this map.
     */
    private void clearInstances() {
        if (instances.isEmpty()) return;
        SceneAssetInstance<?>[] copy = new SceneAssetInstance<?>[instances.size()];
        int cursor = 0;
        for (SceneAssetInstance<?> instance : instances.values()) copy[cursor++] = instance;
        instances.clear();
        for (SceneAssetInstance<?> instance : copy) instance.disposeWithoutOwnerCallback(spatial);
    }

    /**
     * Allocates a positive identifier absent from the live map, wrapping past the signed long
     * range to one. Identifiers are not globally unique across registries.
     *
     * @return unused registry-local identifier
     * @throws IllegalStateException if all positive identifiers are occupied
     */
    private long allocateInstanceId() {
        long start = nextInstanceId;
        do {
            long id = nextInstanceId++;
            if (nextInstanceId <= 0L) nextInstanceId = 1L;
            if (id > 0L && !instances.containsKey(id)) return id;
        } while (nextInstanceId != start);
        throw new IllegalStateException("Scene instance id space exhausted");
    }
}
