/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.SceneDrawClass;
import combatant.client.render.engine.scene.lod.SceneLodProfile;
import combatant.client.render.engine.scene.spatial.SceneSpatialPayload;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.visibility.SceneViewType;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.Objects;

/**
 * Registry-owned world instance referencing an asset without taking ownership of its resources.
 * Mutable transforms, derived bounds and visibility history belong to the instance. Use on the
 * owning render thread; neither mutation nor reads are synchronized. Closing detaches spatial
 * membership but does not close the asset. Transform getters return independent matrix copies.
 *
 * @param <T> asset data type
 */
public final class SceneAssetInstance<T> implements SceneSpatialPayload, AutoCloseable {
    private static final Matrix4f IDENTITY = new Matrix4f();

    private final SceneInstanceRegistry owner;
    private final long instanceId;
    private final T asset;
    private final AABB localBounds;
    private final SceneDrawClass drawClass;
    private final SceneLodProfile lodProfile;
    private final Matrix4f currentWorld = new Matrix4f();
    private final Matrix4f previousWorld = new Matrix4f();
    private final Matrix4f renderedWorld = new Matrix4f();
    private final MutableViewState[] viewStates = new MutableViewState[SceneViewType.values().length];

    private long spatialHandle;
    private long frameId = Long.MIN_VALUE;
    private AABB worldBounds;
    private float lodBiasStops;
    private boolean spawned;
    private boolean motionCut;
    private boolean pendingSpawn = true;
    private boolean pendingMotionCut = true;
    private boolean mirroredTransform;
    private boolean closed;

    SceneAssetInstance(SceneInstanceRegistry owner,
                       long instanceId,
                       T asset,
                       AABB localBounds,
                       Matrix4fc worldTransform,
                       SceneDrawClass drawClass,
                       SceneLodProfile lodProfile) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.instanceId = instanceId;
        this.asset = Objects.requireNonNull(asset, "asset");
        this.localBounds = requireBounds(localBounds, "localBounds");
        this.drawClass = drawClass == null ? SceneDrawClass.CUSTOM : drawClass;
        this.lodProfile = Objects.requireNonNull(lodProfile, "lodProfile");
        setMatrix(currentWorld, worldTransform);
        previousWorld.set(currentWorld);
        renderedWorld.set(currentWorld);
        mirroredTransform = determinant3x3(currentWorld) < 0.0;
        worldBounds = transformBounds(this.localBounds, currentWorld);
        for (int i = 0; i < viewStates.length; i++) viewStates[i] = new MutableViewState();
    }

    /**
     * Registers the derived world bounds with the owner's spatial registry.
     *
     * @param spatial spatial registry associated with the instance owner
     * @throws IllegalStateException if closed or already attached
     */
    void attach(SceneSpatialRegistry spatial) {
        ensureOpen();
        if (spatialHandle != 0L) throw new IllegalStateException("Scene instance is already spatially attached");
        spatialHandle = spatial.register(this, drawClass, worldBounds);
    }

    /**
     * Advances frame history for a new frame identifier and consumes pending spawn and
     * motion-cut flags. Visibility is reset but prior LOD and measured diameters are retained.
     *
     * @param nextFrameId frame identifier; repeating the current identifier is a no-op
     */
    void beginFrame(long nextFrameId) {
        ensureOpen();
        if (frameId == nextFrameId) return;
        // History tracks frame-open transforms, not confirmation of a draw submission.
        // Changes between frames leave renderedWorld intact except for spawn or discontinuity.
        previousWorld.set(renderedWorld);
        renderedWorld.set(currentWorld);
        frameId = nextFrameId;
        spawned = pendingSpawn;
        motionCut = pendingMotionCut || spawned;
        pendingSpawn = false;
        pendingMotionCut = false;
        for (MutableViewState state : viewStates) state.beginFrame(nextFrameId);
    }

    /**
     * Clears active spawn and motion-cut flags for the matching frame without consuming pending flags.
     *
     * @param completedFrameId identifier of the frame being ended
     */
    void endFrame(long completedFrameId) {
        if (frameId != completedFrameId) return;
        spawned = false;
        motionCut = false;
    }

    /**
     * Updates the local-to-world matrix, derived bounds and spatial membership for a changed matrix.
     * A discontinuity resets history even if the matrix is unchanged. For changed matrices,
     * bounds and spatial admission precede publication of the instance matrix and history.
     * This ordering is not a rollback guarantee for failures during index allocation.
     *
     * @param transform finite source matrix, copied; null selects identity
     * @param discontinuity whether to reset history and request a motion cut
     * @return whether matrix components changed; false may still indicate a history reset
     * @throws IllegalStateException if closed or a changed transform has no owned spatial registration
     * @throws IllegalArgumentException if matrix values or computed bounds are invalid
     */
    boolean setWorldTransform(Matrix4fc transform, boolean discontinuity) {
        ensureOpen();
        Matrix4fc target = transform == null ? IDENTITY : transform;
        if (!finite(target)) throw new IllegalArgumentException("World transform contains non-finite values");
        if (sameMatrix(currentWorld, target)) {
            if (discontinuity) {
                previousWorld.set(currentWorld);
                renderedWorld.set(currentWorld);
                markMotionCut();
            }
            return false;
        }
        AABB nextBounds = transformBounds(localBounds, target);
        owner.updateSpatialBounds(this, nextBounds, discontinuity);
        currentWorld.set(target);
        mirroredTransform = determinant3x3(currentWorld) < 0.0;
        if (owner.frameOpen()) renderedWorld.set(currentWorld);
        if (discontinuity || spawned || pendingSpawn) {
            previousWorld.set(currentWorld);
            renderedWorld.set(currentWorld);
            if (discontinuity) markMotionCut();
        }
        worldBounds = nextBounds;
        return true;
    }

    /**
     * Records a visit and LOD measurements for the logical view.
     *
     * @param type non-null view category
     * @param frameId frame identifier associated with the visit
     * @param lodLevel resolved level index
     * @param projectedDiameterPixels projected diameter before bias
     * @param effectiveDiameterPixels diameter after bias
     */
    void markVisible(SceneViewType type, long frameId, int lodLevel,
                     float projectedDiameterPixels, float effectiveDiameterPixels) {
        viewStates[type.ordinal()].markVisible(frameId, lodLevel,
                projectedDiameterPixels, effectiveDiameterPixels);
    }

    /**
     * Returns the retained LOD for this view category, including across invisible frames.
     *
     * @param type non-null view category
     * @return level index, or -1 before the first selection
     */
    int previousLod(SceneViewType type) {
        return viewStates[type.ordinal()].lodLevel;
    }

    /**
     * Removes the stored handle from the owner's spatial registry and clears the handle.
     *
     * @param spatial the registry used to attach this instance
     */
    void detachSpatial(SceneSpatialRegistry spatial) {
        if (spatialHandle == 0L) return;
        spatial.unregister(spatialHandle);
        spatialHandle = 0L;
    }

    /**
     * Detaches membership and invalidates the instance without re-entering the instance registry.
     *
     * @param spatial the registry used to attach this instance
     */
    void disposeWithoutOwnerCallback(SceneSpatialRegistry spatial) {
        if (closed) return;
        detachSpatial(spatial);
        closed = true;
    }

    public long instanceId() { return instanceId; }
    /**
     * Returns the original asset reference; ownership is not transferred.
     */
    public T asset() { return asset; }
    /**
     * Returns the asset-local bounds supplied at registration, in model units.
     */
    public AABB localBounds() { return localBounds; }
    /**
     * Returns the last successfully published world-space bounds.
     */
    public AABB worldBounds() { return worldBounds; }
    public SceneDrawClass drawClass() { return drawClass; }
    public SceneLodProfile lodProfile() { return lodProfile; }
    /**
     * Returns the spatial registry handle, or zero when detached.
     */
    public long spatialHandle() { return spatialHandle; }
    /**
     * Returns the last frame identifier opened for this instance, or {@link Long#MIN_VALUE} initially.
     */
    public long frameId() { return frameId; }
    /**
     * Returns whether the pending spawn flag was consumed for the currently open frame.
     */
    public boolean spawned() { return spawned; }
    /**
     * Returns the active motion-cut flag; cuts requested between frames become active at the next frame opening.
     */
    public boolean motionCut() { return motionCut; }
    /**
     * Returns whether the determinant of the upper-left 3-by-3 matrix is negative.
     */
    public boolean mirroredTransform() { return mirroredTransform; }
    public boolean isClosed() { return closed; }
    public float lodBiasStops() { return lodBiasStops; }

    /**
     * Sets the bias used by subsequent LOD selections.
     *
     * @param lodBiasStops positive values favor coarser LOD; finite values are clamped to
     *                     [-16, 16], nonfinite values select zero
     * @throws IllegalStateException if closed
     */
    public void setLodBiasStops(float lodBiasStops) {
        ensureOpen();
        this.lodBiasStops = Float.isFinite(lodBiasStops)
                ? Math.max(-16.0f, Math.min(16.0f, lodBiasStops)) : 0.0f;
    }

    /**
     * Returns an independent copy of the current local-to-world matrix.
     */
    public Matrix4f currentWorldTransform() { return copyCurrentWorldTransform(new Matrix4f()); }
    /**
     * Returns a copy of the previous frame-history matrix, reset to current on spawn or discontinuity.
     */
    public Matrix4f previousWorldTransform() { return copyPreviousWorldTransform(new Matrix4f()); }
    /**
     * Copies the current local-to-world matrix into caller-owned scratch storage.
     */
    public Matrix4f copyCurrentWorldTransform(Matrix4f destination) {
        return Objects.requireNonNull(destination, "destination").set(currentWorld);
    }
    /**
     * Copies the previous frame-history matrix into caller-owned scratch storage.
     */
    public Matrix4f copyPreviousWorldTransform(Matrix4f destination) {
        return Objects.requireNonNull(destination, "destination").set(previousWorld);
    }

    /**
     * Updates the transform without requesting an explicit motion cut. Derived bounds are
     * recomputed only for a changed matrix. Rejected bounds or a missing spatial registration
     * leave the instance transform, history and bounds unchanged.
     *
     * @param transform finite local-to-world matrix, or null for identity
     * @return whether matrix components changed
     * @throws IllegalStateException if closed or a changed transform has no owned spatial registration
     * @throws IllegalArgumentException if the transform or derived bounds are invalid
     */
    public boolean setWorldTransform(Matrix4fc transform) {
        return setWorldTransform(transform, false);
    }

    /**
     * Updates the transform and requests a motion cut even when the matrix is unchanged.
     * A cut is active in the matching open frame, or pending until the next frame. The
     * update has the same bounds-failure limitations as {@link #setWorldTransform(Matrix4fc)}.
     *
     * @param transform finite local-to-world matrix, or null for identity
     * @return whether matrix components changed, not whether a cut was requested
     * @throws IllegalStateException if closed or a changed transform has no owned spatial registration
     * @throws IllegalArgumentException if the transform or derived bounds are invalid
     */
    public boolean teleport(Matrix4fc transform) {
        return setWorldTransform(transform, true);
    }

    /**
     * Returns an immutable snapshot for one logical view category, not a fresh visibility query.
     *
     * @param type non-null view category
     * @return current visibility flag and retained LOD measurements
     * @throws NullPointerException if type is null
     */
    public SceneInstanceViewState viewState(SceneViewType type) {
        Objects.requireNonNull(type, "type");
        return viewStates[type.ordinal()].snapshot();
    }

    /**
     * Unregisters this instance and its spatial membership. Repeated calls after closing
     * are no-ops; the referenced asset and its resources are not released.
     */
    @Override
    public void close() {
        if (closed) return;
        owner.unregister(this);
    }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Scene asset instance is closed");
    }

    /**
     * Marks a cut immediately for the matching open frame, otherwise defers it.
     */
    private void markMotionCut() {
        if (owner.frameOpen() && frameId == owner.frameId()) motionCut = true;
        else pendingMotionCut = true;
    }

    /**
     * Copies the source (or identity) into the target before checking all components for
     * finiteness. On rejection the target may already contain the copied values.
     */
    private static void setMatrix(Matrix4f target, Matrix4fc source) {
        if (source == null) target.identity();
        else target.set(source);
        if (!finite(target)) throw new IllegalArgumentException("World transform contains non-finite values");
    }


    private static boolean sameMatrix(Matrix4fc a, Matrix4fc b) {
        return a.m00() == b.m00() && a.m01() == b.m01() && a.m02() == b.m02() && a.m03() == b.m03()
                && a.m10() == b.m10() && a.m11() == b.m11() && a.m12() == b.m12() && a.m13() == b.m13()
                && a.m20() == b.m20() && a.m21() == b.m21() && a.m22() == b.m22() && a.m23() == b.m23()
                && a.m30() == b.m30() && a.m31() == b.m31() && a.m32() == b.m32() && a.m33() == b.m33();
    }

    private static double determinant3x3(Matrix4fc m) {
        return (double) m.m00() * ((double) m.m11() * m.m22() - (double) m.m21() * m.m12())
                - (double) m.m10() * ((double) m.m01() * m.m22() - (double) m.m21() * m.m02())
                + (double) m.m20() * ((double) m.m01() * m.m12() - (double) m.m11() * m.m02());
    }

    private static boolean finite(Matrix4fc matrix) {
        return Float.isFinite(matrix.m00()) && Float.isFinite(matrix.m01()) && Float.isFinite(matrix.m02()) && Float.isFinite(matrix.m03())
                && Float.isFinite(matrix.m10()) && Float.isFinite(matrix.m11()) && Float.isFinite(matrix.m12()) && Float.isFinite(matrix.m13())
                && Float.isFinite(matrix.m20()) && Float.isFinite(matrix.m21()) && Float.isFinite(matrix.m22()) && Float.isFinite(matrix.m23())
                && Float.isFinite(matrix.m30()) && Float.isFinite(matrix.m31()) && Float.isFinite(matrix.m32()) && Float.isFinite(matrix.m33());
    }

    private static AABB requireBounds(AABB bounds, String label) {
        if (bounds == null) throw new IllegalArgumentException(label + " is required");
        if (!Double.isFinite(bounds.minX) || !Double.isFinite(bounds.minY) || !Double.isFinite(bounds.minZ)
                || !Double.isFinite(bounds.maxX) || !Double.isFinite(bounds.maxY)
                || !Double.isFinite(bounds.maxZ)) {
            throw new IllegalArgumentException(label + " contains non-finite values");
        }
        if (bounds.minX > bounds.maxX || bounds.minY > bounds.maxY || bounds.minZ > bounds.maxZ) {
            throw new IllegalArgumentException(label + " is inverted");
        }
        return bounds;
    }

    /**
     * Computes world-space axis-aligned bounds from the eight transformed local corners.
     * For affine matrices these enclose the transformed box, subject to rounding. The
     * implementation also divides corner coordinates by homogeneous w when w is neither
     * zero nor one; arbitrary projective transforms are not guaranteed conservative.
     *
     * @param box finite local-space bounds
     * @param m local-to-world matrix
     * @return new finite world-space box
     * @throws IllegalArgumentException if the resulting bounds are invalid
     */
    private static AABB transformBounds(AABB box, Matrix4fc m) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            double x = (corner & 1) == 0 ? box.minX : box.maxX;
            double y = (corner & 2) == 0 ? box.minY : box.maxY;
            double z = (corner & 4) == 0 ? box.minZ : box.maxZ;
            double tx = m.m00() * x + m.m10() * y + m.m20() * z + m.m30();
            double ty = m.m01() * x + m.m11() * y + m.m21() * z + m.m31();
            double tz = m.m02() * x + m.m12() * y + m.m22() * z + m.m32();
            double tw = m.m03() * x + m.m13() * y + m.m23() * z + m.m33();
            if (tw != 0.0 && tw != 1.0) {
                tx /= tw; ty /= tw; tz /= tw;
            }
            minX = Math.min(minX, tx); minY = Math.min(minY, ty); minZ = Math.min(minZ, tz);
            maxX = Math.max(maxX, tx); maxY = Math.max(maxY, ty); maxZ = Math.max(maxZ, tz);
        }
        return requireBounds(new AABB(minX, minY, minZ, maxX, maxY, maxZ), "worldBounds");
    }

    /**
     * Frame-local visibility with LOD measurements retained across frame openings.
     */
    private static final class MutableViewState {
        long frameId = Long.MIN_VALUE;
        boolean visible;
        int lodLevel = -1;
        float projectedDiameterPixels;
        float effectiveDiameterPixels;
        private SceneInstanceViewState cached;

        void beginFrame(long nextFrameId) {
            if (frameId == nextFrameId) return;
            frameId = nextFrameId;
            visible = false;
            cached = null;
        }

        void markVisible(long nextFrameId, int nextLodLevel,
                         float nextProjectedDiameterPixels, float nextEffectiveDiameterPixels) {
            frameId = nextFrameId;
            visible = true;
            lodLevel = nextLodLevel;
            projectedDiameterPixels = nextProjectedDiameterPixels;
            effectiveDiameterPixels = nextEffectiveDiameterPixels;
            cached = null;
        }

        SceneInstanceViewState snapshot() {
            SceneInstanceViewState snapshot = cached;
            if (snapshot == null) {
                snapshot = new SceneInstanceViewState(frameId, visible, lodLevel,
                        projectedDiameterPixels, effectiveDiameterPixels);
                cached = snapshot;
            }
            return snapshot;
        }
    }
}
