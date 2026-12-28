/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import combatant.client.render.engine.scene.visibility.SceneViewContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Conservative CPU Hi-Z occlusion test over a shared depth pyramid. Returns true only when
 * the complete projected box sits behind the farthest occluder depth of every covered tile.
 * Near-plane crossing, invalid inputs, unknown orientation or an empty/hole-covered region
 * all fail open as not occluded.
 */
public final class HiZOcclusionQuery {
    private static final float DEPTH_EPSILON = 1.0e-6f;

    private HiZOcclusionQuery() {
    }

    public static boolean isOccluded(HiZDepthPyramid pyramid,
                                     SceneViewContext view,
                                     AABB worldBox,
                                     float screenPaddingPixels) {
        if (pyramid == null || view == null || !validBox(worldBox)
                || !Float.isFinite(screenPaddingPixels) || screenPaddingPixels < 0.0f) {
            return false;
        }
        Matrix4f clipFromWorld = clipFromWorld(view);
        if (clipFromWorld == null) return false;
        int width = pyramid.layout().sourceWidth();
        int height = pyramid.layout().sourceHeight();
        if (width != view.viewportWidth() || height != view.viewportHeight()) return false;

        Vec3 camera = view.cameraPosition();
        float minPixelX = Float.POSITIVE_INFINITY;
        float minPixelY = Float.POSITIVE_INFINITY;
        float maxPixelX = Float.NEGATIVE_INFINITY;
        float maxPixelY = Float.NEGATIVE_INFINITY;
        float nearestDepth = pyramid.convention().farDepth();
        for (int corner = 0; corner < 8; corner++) {
            double worldX = (corner & 1) == 0 ? worldBox.minX : worldBox.maxX;
            double worldY = (corner & 2) == 0 ? worldBox.minY : worldBox.maxY;
            double worldZ = (corner & 4) == 0 ? worldBox.minZ : worldBox.maxZ;
            float localX = (float) (worldX - camera.x);
            float localY = (float) (worldY - camera.y);
            float localZ = (float) (worldZ - camera.z);
            if (!Float.isFinite(localX) || !Float.isFinite(localY) || !Float.isFinite(localZ)) return false;
            float clipX = clipFromWorld.m00() * localX + clipFromWorld.m10() * localY
                    + clipFromWorld.m20() * localZ + clipFromWorld.m30();
            float clipY = clipFromWorld.m01() * localX + clipFromWorld.m11() * localY
                    + clipFromWorld.m21() * localZ + clipFromWorld.m31();
            float clipZ = clipFromWorld.m02() * localX + clipFromWorld.m12() * localY
                    + clipFromWorld.m22() * localZ + clipFromWorld.m32();
            float clipW = clipFromWorld.m03() * localX + clipFromWorld.m13() * localY
                    + clipFromWorld.m23() * localZ + clipFromWorld.m33();
            if (!(clipW > 1.0e-6f) || !Float.isFinite(clipW)) return false;
            float ndcX = clipX / clipW;
            float ndcY = clipY / clipW;
            float ndcZ = clipZ / clipW;
            float depth = view.zeroToOneDepth() ? ndcZ : ndcZ * 0.5f + 0.5f;
            if (!Float.isFinite(ndcX) || !Float.isFinite(ndcY) || !Float.isFinite(depth)
                    || depth < -DEPTH_EPSILON || depth > 1.0f + DEPTH_EPSILON) {
                return false;
            }
            depth = Math.max(0.0f, Math.min(1.0f, depth));
            float pixelX = (ndcX * 0.5f + 0.5f) * width;
            float pixelY = (ndcY * 0.5f + 0.5f) * height;
            if (pixelX < minPixelX) minPixelX = pixelX;
            if (pixelX > maxPixelX) maxPixelX = pixelX;
            if (pixelY < minPixelY) minPixelY = pixelY;
            if (pixelY > maxPixelY) maxPixelY = pixelY;
            nearestDepth = pyramid.convention() == HiZDepthPyramid.Convention.REVERSED_Z
                    ? Math.max(nearestDepth, depth)
                    : Math.min(nearestDepth, depth);
        }
        if (maxPixelX < 0.0f || minPixelX >= width || maxPixelY < 0.0f || minPixelY >= height) {
            return false;
        }
        int minX = Math.max(0, (int) Math.floor(minPixelX - screenPaddingPixels));
        int maxX = Math.min(width - 1, (int) Math.floor(maxPixelX + screenPaddingPixels));
        int minY = Math.max(0, (int) Math.floor(minPixelY - screenPaddingPixels));
        int maxY = Math.min(height - 1, (int) Math.floor(maxPixelY + screenPaddingPixels));
        if (minX > maxX || minY > maxY) return false;

        HiZLayout layout = pyramid.layout();
        int level = layout.levels() - 1;
        for (int candidate = 0; candidate < layout.levels(); candidate++) {
            int x0 = layout.tileX(candidate, minX);
            int x1 = layout.tileX(candidate, maxX);
            int y0 = layout.tileY(candidate, minY);
            int y1 = layout.tileY(candidate, maxY);
            if (x1 - x0 <= 1 && y1 - y0 <= 1) {
                level = candidate;
                break;
            }
        }
        int x0 = layout.tileX(level, minX);
        int x1 = layout.tileX(level, maxX);
        int y0 = layout.tileY(level, minY);
        int y1 = layout.tileY(level, maxY);
        float farDepth = pyramid.farDepth(level, x0, y0, x1, y1);
        return pyramid.convention() == HiZDepthPyramid.Convention.REVERSED_Z
                ? farDepth > nearestDepth + DEPTH_EPSILON
                : farDepth < nearestDepth - DEPTH_EPSILON;
    }

    private static Matrix4f clipFromWorld(SceneViewContext view) {
        try {
            Matrix4f clip = new Matrix4f(view.projectionMatrix()).mul(view.viewMatrix());
            return clip.isFinite() ? clip : null;
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static boolean validBox(AABB box) {
        if (box == null) return false;
        return Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ)
                && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ)
                && box.minX <= box.maxX && box.minY <= box.maxY && box.minZ <= box.maxZ;
    }
}
