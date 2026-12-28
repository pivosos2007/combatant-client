/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

/**
 * Projects conservative local-effect bounds into a target-local scissor rectangle.
 * Unknown, non-finite or near-plane-straddling bounds return null so callers fall back to
 * the ordinary fullscreen draw instead of risking clipped visual output.
 */
public final class WorldPostProcessRegion {
    private static final double MIN_CLIP_W = 1.0e-4;
    private static final NativeDrawScissor EMPTY = new NativeDrawScissor(0, 0, 0, 0);

    private WorldPostProcessRegion() {
    }

    /**
     * Projects all eight corners of a world-space box through the camera-relative view-projection.
     * The returned rectangle is clipped to the target extent and expanded by {@code paddingPixels}
     * for rasterization/AA spill. An empty rectangle means the complete box is offscreen; null
     * means no conservative region could be established and the caller must draw fullscreen.
     */
    public static @Nullable NativeDrawScissor project(@Nullable Matrix4fc viewProjection,
                                                       @Nullable Vec3 cameraPosition,
                                                       @Nullable AABB bounds,
                                                       int targetWidth,
                                                       int targetHeight,
                                                       double paddingPixels) {
        if (bounds == null) return null;
        return project(viewProjection, cameraPosition,
                bounds.minX, bounds.minY, bounds.minZ,
                bounds.maxX, bounds.maxY, bounds.maxZ,
                targetWidth, targetHeight, paddingPixels);
    }

    /**
     * Primitive-bounds variant of {@link #project(Matrix4fc, Vec3, AABB, int, int, double)}
     * for per-frame region checks that should not allocate temporary box objects.
     */
    public static @Nullable NativeDrawScissor project(@Nullable Matrix4fc viewProjection,
                                                       @Nullable Vec3 cameraPosition,
                                                       double minX, double minY, double minZ,
                                                       double maxX, double maxY, double maxZ,
                                                       int targetWidth,
                                                       int targetHeight,
                                                       double paddingPixels) {
        if (viewProjection == null || cameraPosition == null
                || targetWidth <= 0 || targetHeight <= 0
                || !Double.isFinite(paddingPixels) || paddingPixels < 0.0) {
            return null;
        }
        double pixelMinX = Double.POSITIVE_INFINITY;
        double pixelMinY = Double.POSITIVE_INFINITY;
        double pixelMaxX = Double.NEGATIVE_INFINITY;
        double pixelMaxY = Double.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            double x = (corner & 1) == 0 ? minX : maxX;
            double y = (corner & 2) == 0 ? minY : maxY;
            double z = (corner & 4) == 0 ? minZ : maxZ;
            double localX = x - cameraPosition.x;
            double localY = y - cameraPosition.y;
            double localZ = z - cameraPosition.z;
            double clipX = element(viewProjection.m00(), localX)
                    + element(viewProjection.m10(), localY)
                    + element(viewProjection.m20(), localZ)
                    + viewProjection.m30();
            double clipY = element(viewProjection.m01(), localX)
                    + element(viewProjection.m11(), localY)
                    + element(viewProjection.m21(), localZ)
                    + viewProjection.m31();
            double clipW = element(viewProjection.m03(), localX)
                    + element(viewProjection.m13(), localY)
                    + element(viewProjection.m23(), localZ)
                    + viewProjection.m33();
            if (!Double.isFinite(clipX) || !Double.isFinite(clipY)
                    || !Double.isFinite(clipW) || !(clipW > MIN_CLIP_W)) {
                return null;
            }
            double ndcX = clipX / clipW;
            double ndcY = clipY / clipW;
            if (!Double.isFinite(ndcX) || !Double.isFinite(ndcY)) return null;
            double pixelX = (ndcX * 0.5 + 0.5) * targetWidth;
            double pixelY = (0.5 - ndcY * 0.5) * targetHeight;
            pixelMinX = Math.min(pixelMinX, pixelX);
            pixelMinY = Math.min(pixelMinY, pixelY);
            pixelMaxX = Math.max(pixelMaxX, pixelX);
            pixelMaxY = Math.max(pixelMaxY, pixelY);
        }

        double left = Math.max(0.0, Math.min(targetWidth, Math.floor(pixelMinX - paddingPixels)));
        double top = Math.max(0.0, Math.min(targetHeight, Math.floor(pixelMinY - paddingPixels)));
        double right = Math.max(0.0, Math.min(targetWidth, Math.ceil(pixelMaxX + paddingPixels)));
        double bottom = Math.max(0.0, Math.min(targetHeight, Math.ceil(pixelMaxY + paddingPixels)));
        if (!(right > left) || !(bottom > top)) return EMPTY;
        return new NativeDrawScissor((int) left, (int) top, (int) (right - left), (int) (bottom - top));
    }

    /**
     * Unions two already clipped rectangles. Null represents an unbounded fullscreen fallback
     * and is absorbing; an empty rectangle contributes no pixels.
     */
    public static @Nullable NativeDrawScissor union(@Nullable NativeDrawScissor first,
                                                     @Nullable NativeDrawScissor second) {
        if (first == null || second == null) return null;
        if (first.empty()) return second;
        if (second.empty()) return first;
        int left = Math.min(first.x(), second.x());
        int top = Math.min(first.y(), second.y());
        long right = Math.max((long) first.x() + first.width(), (long) second.x() + second.width());
        long bottom = Math.max((long) first.y() + first.height(), (long) second.y() + second.height());
        long width = right - left;
        long height = bottom - top;
        if (width > Integer.MAX_VALUE || height > Integer.MAX_VALUE) return null;
        return new NativeDrawScissor(left, top, (int) width, (int) height);
    }

    /** Returns whether the region covers the complete target and cannot save any raster work. */
    public static boolean coversTarget(@Nullable NativeDrawScissor region, int targetWidth, int targetHeight) {
        return region != null && targetWidth > 0 && targetHeight > 0
                && region.x() == 0 && region.y() == 0
                && region.width() == targetWidth && region.height() == targetHeight;
    }

    /**
     * Maps a clipped source rectangle into a differently sized target, rounding outward and
     * adding an optional target-pixel pad so resampling neighbours remain valid. Returns null
     * when the mapping cannot be represented safely.
     */
    public static @Nullable NativeDrawScissor scaleTo(@Nullable NativeDrawScissor region,
                                                       int sourceWidth,
                                                       int sourceHeight,
                                                       int targetWidth,
                                                       int targetHeight,
                                                       int paddingPixels) {
        if (region == null || sourceWidth <= 0 || sourceHeight <= 0
                || targetWidth <= 0 || targetHeight <= 0 || paddingPixels < 0) {
            return null;
        }
        if (region.empty()) return EMPTY;
        double scaleX = (double) targetWidth / sourceWidth;
        double scaleY = (double) targetHeight / sourceHeight;
        double left = Math.floor(region.x() * scaleX) - paddingPixels;
        double top = Math.floor(region.y() * scaleY) - paddingPixels;
        double right = Math.ceil(((double) region.x() + region.width()) * scaleX) + paddingPixels;
        double bottom = Math.ceil(((double) region.y() + region.height()) * scaleY) + paddingPixels;
        if (!Double.isFinite(left) || !Double.isFinite(top)
                || !Double.isFinite(right) || !Double.isFinite(bottom)) {
            return null;
        }
        left = Math.clamp(left, 0.0, targetWidth);
        top = Math.clamp(top, 0.0, targetHeight);
        right = Math.clamp(right, 0.0, targetWidth);
        bottom = Math.clamp(bottom, 0.0, targetHeight);
        if (!(right > left) || !(bottom > top)) return EMPTY;
        return new NativeDrawScissor((int) left, (int) top, (int) (right - left), (int) (bottom - top));
    }

    /**
     * Maps a clipped source rectangle into a target selected by an explicit effect resolution
     * policy, using the policy's ceil-divided extents before applying outward rounding and padding.
     */
    public static @Nullable NativeDrawScissor scaleTo(@Nullable NativeDrawScissor region,
                                                       int sourceWidth, int sourceHeight,
                                                       @Nullable EffectResolutionPolicy policy,
                                                       int paddingPixels) {
        if (policy == null || sourceWidth <= 0 || sourceHeight <= 0) return null;
        return scaleTo(region, sourceWidth, sourceHeight,
                policy.reducedExtent(sourceWidth), policy.reducedExtent(sourceHeight), paddingPixels);
    }

    private static double element(float value, double coordinate) {
        return (double) value * coordinate;
    }
}
