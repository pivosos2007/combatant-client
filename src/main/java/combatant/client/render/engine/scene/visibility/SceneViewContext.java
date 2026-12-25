/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.visibility;

import combatant.client.render.engine.core.CombatantWorldMatrices;
import combatant.client.render.engine.core.RenderFrameContext;
import combatant.client.render.engine.core.policy.VisibilityProvider;
import combatant.client.render.engine.rhi.RhiCapabilities;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * View-specific inputs for scene visibility and projected-size estimation. Matrices are
 * copied at construction and on access. The section provider is a borrowed live service,
 * not a snapshot of its visibility results; use it on the owning render path.
 * PRIMARY prefers the unjittered render projection for size estimates and the frustum
 * projection for culling. Their availability is separate from section-provider admission.
 */
public final class SceneViewContext {
    private final long frameId;
    private final SceneViewType type;
    private final Vec3 cameraPosition;
    private final Matrix4f viewMatrix;
    private final Matrix4f projectionMatrix;
    private final Matrix4f frustumProjectionMatrix;
    private final int viewportWidth;
    private final int viewportHeight;
    private final boolean zeroToOneDepth;
    private final boolean stableProjectionAvailable;
    private final VisibilityProvider sectionVisibilityProvider;
    private final boolean sectionVisibilityEnabled;
    private final SceneFrustum frustum;
    private final @Nullable CombatantWorldMatrices.Snapshot sourceMatrices;

    /**
     * Takes ownership of the supplied matrices instead of copying them again. Callers must
     * pass fresh matrices from external inputs or the immutable matrices of another context.
     */
    private SceneViewContext(long frameId,
                             SceneViewType type,
                             Vec3 cameraPosition,
                             Matrix4f viewMatrix,
                             Matrix4f projectionMatrix,
                             Matrix4f frustumProjectionMatrix,
                             int viewportWidth,
                             int viewportHeight,
                             boolean zeroToOneDepth,
                             boolean stableProjectionAvailable,
                             VisibilityProvider sectionVisibilityProvider,
                             boolean sectionVisibilityEnabled,
                             SceneFrustum preparedFrustum,
                             @Nullable CombatantWorldMatrices.Snapshot sourceMatrices) {
        this.frameId = frameId;
        this.type = type == null ? SceneViewType.DEBUG : type;
        this.cameraPosition = cameraPosition == null ? Vec3.ZERO : cameraPosition;
        this.viewMatrix = viewMatrix;
        this.projectionMatrix = projectionMatrix;
        this.frustumProjectionMatrix = frustumProjectionMatrix;
        this.viewportWidth = Math.max(1, viewportWidth);
        this.viewportHeight = Math.max(1, viewportHeight);
        this.zeroToOneDepth = zeroToOneDepth;
        this.stableProjectionAvailable = stableProjectionAvailable;
        this.sectionVisibilityProvider = sectionVisibilityProvider == null
                ? VisibilityProvider.ALWAYS_VISIBLE : sectionVisibilityProvider;
        this.sectionVisibilityEnabled = sectionVisibilityEnabled;
        this.frustum = preparedFrustum != null ? preparedFrustum
                : new SceneFrustum(this.viewMatrix, this.frustumProjectionMatrix, this.cameraPosition, zeroToOneDepth);
        this.sourceMatrices = sourceMatrices;
    }

    /**
     * Builds the primary context from the frame snapshot. Stable inputs require a world
     * matrix snapshot with a camera origin and a finite derived frustum view-projection.
     * Camera/identity matrices are fallback values, not evidence that stable culling is
     * available. Section visibility is requested independently.
     *
     * @param frame non-null frame context
     * @param capabilities active backend capabilities; null selects negative-one-to-one clip depth
     * @return primary view context for the frame
     * @throws IllegalArgumentException if frame is null
     */
    public static SceneViewContext primary(RenderFrameContext frame, RhiCapabilities capabilities) {
        if (frame == null) throw new IllegalArgumentException("render frame context is required");
        var matrices = frame.worldMatrices();
        boolean stableAvailable = matrices != null && matrices.cameraPosition() != null;
        Matrix4f view = stableAvailable ? matrices.copyPosition(new Matrix4f()) : null;
        Matrix4f stableProjection = stableAvailable
                ? matrices.copyProjection(CombatantWorldMatrices.Projection.UNJITTERED_RENDER, new Matrix4f()) : null;
        Matrix4f frustumProjection = stableAvailable
                ? matrices.copyProjection(CombatantWorldMatrices.Projection.FRUSTUM, new Matrix4f()) : null;

        if (view == null && frame.camera() != null) view = frame.camera().copyModelView(new Matrix4f());
        if (stableProjection == null && frame.camera() != null) stableProjection = frame.camera().copyProjection(new Matrix4f());
        if (frustumProjection == null) frustumProjection = stableProjection;
        if (view == null) view = new Matrix4f();
        if (stableProjection == null) stableProjection = new Matrix4f();
        if (frustumProjection == null) frustumProjection = new Matrix4f(stableProjection);

        Vec3 camera = stableAvailable ? matrices.cameraPosition()
                : frame.camera() != null ? frame.camera().position() : Vec3.ZERO;
        int width = frame.viewport() != null ? frame.viewport().framebufferWidth() : 1;
        int height = frame.viewport() != null ? frame.viewport().framebufferHeight() : 1;
        boolean zeroToOne = capabilities != null && capabilities.zeroToOneDepth();
        SceneFrustum prepared = null;
        if (stableAvailable) {
            Matrix4f frustumClip = new Matrix4f();
            stableAvailable = matrices.copyViewProjection(CombatantWorldMatrices.Projection.FRUSTUM, frustumClip);
            if (stableAvailable) prepared = new SceneFrustum(frustumClip, camera, zeroToOne);
        }
        return new SceneViewContext(
                frame.frameId(), SceneViewType.PRIMARY, camera,
                view, stableProjection, frustumProjection,
                width, height, zeroToOne, stableAvailable,
                frame.visibilityProvider(), true, prepared, stableAvailable ? matrices : null
        );
    }

    /**
     * Checks whether this stable PRIMARY context represents exactly the same view inputs
     * as the supplied frame. Fallback views and other view types are never reused.
     *
     * @param frame frame context to compare
     * @param zeroToOneDepth clip-depth convention for the requested frame
     * @return true when invoking {@link #primary(RenderFrameContext, RhiCapabilities)}
     *         would produce an equivalent context
     */
    public boolean matchesPrimaryInputs(RenderFrameContext frame, boolean zeroToOneDepth) {
        if (frame == null || type != SceneViewType.PRIMARY || frameId != frame.frameId()
                || !stableProjectionAvailable || sourceMatrices == null
                || sourceMatrices != frame.worldMatrices()) {
            return false;
        }
        var viewport = frame.viewport();
        int width = viewport != null ? Math.max(1, viewport.framebufferWidth()) : 1;
        int height = viewport != null ? Math.max(1, viewport.framebufferHeight()) : 1;
        if (width != viewportWidth || height != viewportHeight || this.zeroToOneDepth != zeroToOneDepth) {
            return false;
        }
        VisibilityProvider provider = frame.visibilityProvider() == null
                ? VisibilityProvider.ALWAYS_VISIBLE : frame.visibilityProvider();
        return sectionVisibilityProvider == provider;
    }

    /**
     * Builds a non-primary context with caller-provided matrices, treated as stable without
     * validating their finiteness. Section visibility is disabled; primary occlusion results
     * must not be reused for an unrelated view.
     *
     * @param frameId rendering frame identifier
     * @param type non-primary view category; null selects DEBUG
     * @param cameraPosition world-space origin; null selects zero
     * @param viewMatrix non-null transform of camera-relative positions into view space
     * @param projectionMatrix non-null clip projection, also used to extract the frustum
     * @param viewportWidth framebuffer pixel width, clamped to at least one
     * @param viewportHeight framebuffer pixel height, clamped to at least one
     * @param zeroToOneDepth whether clip Z lies in [0, w] rather than [-w, w]
     * @return secondary view context
     * @throws IllegalArgumentException if type is PRIMARY
     */
    public static SceneViewContext secondary(long frameId,
                                              SceneViewType type,
                                              Vec3 cameraPosition,
                                              Matrix4fc viewMatrix,
                                              Matrix4fc projectionMatrix,
                                              int viewportWidth,
                                              int viewportHeight,
                                              boolean zeroToOneDepth) {
        if (type == SceneViewType.PRIMARY) {
            throw new IllegalArgumentException("Use primary(...) for the primary camera view");
        }
        Matrix4f copyView = new Matrix4f(viewMatrix);
        Matrix4f copyProjection = new Matrix4f(projectionMatrix);
        return new SceneViewContext(
                frameId, type, cameraPosition,
                copyView, copyProjection, copyProjection,
                viewportWidth, viewportHeight, zeroToOneDepth, true,
                VisibilityProvider.ALWAYS_VISIBLE, false, null, null
        );
    }

    /**
     * Returns a context with the same view inputs and frustum but a different borrowed
     * section provider. The caller must ensure the provider belongs to this view.
     *
     * @param provider provider for this view; null or ALWAYS_VISIBLE disables section rejection
     * @return new context sharing the existing frustum
     */
    public SceneViewContext withSectionVisibility(VisibilityProvider provider) {
        return new SceneViewContext(
                frameId, type, cameraPosition, viewMatrix, projectionMatrix, frustumProjectionMatrix,
                viewportWidth, viewportHeight, zeroToOneDepth, stableProjectionAvailable,
                provider, provider != null && provider != VisibilityProvider.ALWAYS_VISIBLE, frustum, sourceMatrices
        );
    }

    /**
     * Returns the frame identifier associated with this view.
     */
    public long frameId() { return frameId; }
    /**
     * Returns the logical view category, not a unique identifier for a camera or probe.
     */
    public SceneViewType type() { return type; }
    /**
     * Returns the world-space origin subtracted before applying the view matrix.
     */
    public Vec3 cameraPosition() { return cameraPosition; }
    /**
     * Returns an independent copy of the camera-relative view matrix.
     */
    public Matrix4f viewMatrix() { return new Matrix4f(viewMatrix); }
    /**
     * Returns an independent copy of the projection used by the projected-size estimate.
     */
    public Matrix4f projectionMatrix() { return new Matrix4f(projectionMatrix); }
    /**
     * Returns an independent copy of the projection used for frustum extraction.
     */
    public Matrix4f frustumProjectionMatrix() { return new Matrix4f(frustumProjectionMatrix); }
    /**
     * Returns the framebuffer width in pixels, at least one.
     */
    public int viewportWidth() { return viewportWidth; }
    /**
     * Returns the framebuffer height in pixels, at least one.
     */
    public int viewportHeight() { return viewportHeight; }
    /**
     * Returns the clip-depth convention used for plane extraction, independent of reverse-Z.
     */
    public boolean zeroToOneDepth() { return zeroToOneDepth; }
    /**
     * Returns the stable-input admission flag, not proof that every projection is valid.
     */
    public boolean stableProjectionAvailable() { return stableProjectionAvailable; }
    /**
     * Returns the borrowed provider; its results are not frozen by this context.
     */
    public VisibilityProvider sectionVisibilityProvider() { return sectionVisibilityProvider; }
    /**
     * Returns the section-visibility request flag; the service separately checks the provider.
     */
    public boolean sectionVisibilityEnabled() { return sectionVisibilityEnabled; }
    /**
     * Returns the extracted frustum, which may be based on fallback matrices. Use
     * isInStableFrustum to honor the stable-input admission flag.
     */
    public SceneFrustum frustum() { return frustum; }

    /**
     * Tests the world-space box against the stable frustum. An unavailable stable projection
     * passes the test; a null box also passes the underlying frustum check.
     *
     * @param box world-space bounds, possibly null
     * @return false only if the stable frustum rejects the box
     */
    public boolean isInStableFrustum(AABB box) {
        return !stableProjectionAvailable || frustum.isVisible(box);
    }

    /**
     * Estimates the projected radius using the larger horizontal/vertical diagonal projection
     * scale divided by the absolute homogeneous w of the sphere center. Supports ordinary
     * perspective and orthographic projections but is not a conservative silhouette bound.
     * Does not test whether the center lies in front of the camera or inside the frustum.
     *
     * @param worldX sphere center X in world units
     * @param worldY sphere center Y in world units
     * @param worldZ sphere center Z in world units
     * @param radius world-space radius; negative finite values are clamped to zero
     * @return estimated radius in framebuffer pixels; positive infinity if stable projection
     *         is unavailable or center w is non-finite or too small; other non-finite inputs
     *         or arithmetic overflow may produce a non-finite result
     */
    public float projectedSphereRadiusPixels(double worldX, double worldY, double worldZ, double radius) {
        if (!stableProjectionAvailable) return Float.POSITIVE_INFINITY;
        float localX = (float) (worldX - cameraPosition.x);
        float localY = (float) (worldY - cameraPosition.y);
        float localZ = (float) (worldZ - cameraPosition.z);
        float viewX = org.joml.Math.fma(viewMatrix.m00(), localX,
                org.joml.Math.fma(viewMatrix.m10(), localY,
                        org.joml.Math.fma(viewMatrix.m20(), localZ, viewMatrix.m30())));
        float viewY = org.joml.Math.fma(viewMatrix.m01(), localX,
                org.joml.Math.fma(viewMatrix.m11(), localY,
                        org.joml.Math.fma(viewMatrix.m21(), localZ, viewMatrix.m31())));
        float viewZ = org.joml.Math.fma(viewMatrix.m02(), localX,
                org.joml.Math.fma(viewMatrix.m12(), localY,
                        org.joml.Math.fma(viewMatrix.m22(), localZ, viewMatrix.m32())));
        float viewW = org.joml.Math.fma(viewMatrix.m03(), localX,
                org.joml.Math.fma(viewMatrix.m13(), localY,
                        org.joml.Math.fma(viewMatrix.m23(), localZ, viewMatrix.m33())));
        float clipW = org.joml.Math.fma(projectionMatrix.m03(), viewX,
                org.joml.Math.fma(projectionMatrix.m13(), viewY,
                        org.joml.Math.fma(projectionMatrix.m23(), viewZ,
                                projectionMatrix.m33() * viewW)));
        float w = Math.abs(clipW);
        if (!(w > 1.0e-6f) || !Float.isFinite(w)) return Float.POSITIVE_INFINITY;

        float pixelsPerUnitX = Math.abs(projectionMatrix.m00()) * viewportWidth * 0.5f / w;
        float pixelsPerUnitY = Math.abs(projectionMatrix.m11()) * viewportHeight * 0.5f / w;
        float pixelsPerUnit = Math.max(pixelsPerUnitX, pixelsPerUnitY);
        return (float) (Math.max(0.0, radius) * pixelsPerUnit);
    }

    /**
     * Returns twice the estimated radius, with the same coordinate, validity and approximation
     * contract as {@link #projectedSphereRadiusPixels(double, double, double, double)}.
     *
     * @param worldX world-space center X
     * @param worldY world-space center Y
     * @param worldZ world-space center Z
     * @param radius world-space radius
     * @return estimated diameter in framebuffer pixels
     */
    public float projectedSphereDiameterPixels(double worldX, double worldY, double worldZ, double radius) {
        return projectedSphereRadiusPixels(worldX, worldY, worldZ, radius) * 2.0f;
    }
}
