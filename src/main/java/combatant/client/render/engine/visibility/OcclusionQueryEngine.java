/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import net.minecraft.world.phys.AABB;

/**
 * Conservative voxel line-of-sight queries over an immutable {@link OcclusionWorld}.
 *
 * <p>A target box is reported occluded only when every sampled camera position inside the
 * supplied camera cell is separated from every sampled target point by an opaque full cube.
 * Partial shapes, transparent blocks, unloaded sections and invalid inputs fail open. The
 * camera cell form lets one result remain valid while the actual camera moves inside that
 * small cell; the point form is used by explicit on-demand queries.</p>
 */
public final class OcclusionQueryEngine {
    public enum RayOutcome {
        CLEAR,
        BLOCKED,
        UNKNOWN
    }

    public enum VisibilityResult {
        VISIBLE,
        OCCLUDED,
        UNKNOWN
    }

    private static final double MIN_SAMPLE_SPACING = 0.5;
    private static final int MAX_SAMPLES_PER_AXIS = 7;
    private static final double CORNER_INSET = 1.0e-4;
    private static final double TIE_EPSILON = 1.0e-12;

    private OcclusionQueryEngine() {
    }

    /**
     * Evaluates a target box from every corner of the camera cell. A positive max distance
     * skips boxes whose nearest point is farther away; non-positive values mean no distance
     * cutoff.
     */
    public static VisibilityResult evaluate(OcclusionWorld world,
                                            AABB cameraCell,
                                            AABB targetBox,
                                            double maxDistance) {
        if (!validWorld(world) || !validBox(cameraCell) || !validBox(targetBox)) {
            return VisibilityResult.UNKNOWN;
        }
        return evaluatePrimitive(world,
                cameraCell.minX, cameraCell.minY, cameraCell.minZ,
                cameraCell.maxX, cameraCell.maxY, cameraCell.maxZ,
                targetBox, maxDistance);
    }

    /** Synchronous query from one exact point. */
    public static VisibilityResult evaluateFromPoint(OcclusionWorld world,
                                                     double x, double y, double z,
                                                     AABB targetBox,
                                                     double maxDistance) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            return VisibilityResult.UNKNOWN;
        }
        if (!validWorld(world) || !validBox(targetBox)) {
            return VisibilityResult.UNKNOWN;
        }
        return evaluatePrimitive(world, x, y, z, x, y, z, targetBox, maxDistance);
    }

    private static VisibilityResult evaluatePrimitive(OcclusionWorld world,
                                                      double cameraMinX, double cameraMinY, double cameraMinZ,
                                                      double cameraMaxX, double cameraMaxY, double cameraMaxZ,
                                                      AABB targetBox,
                                                      double maxDistance) {
        if (!validWorld(world) || !validBox(targetBox)) {
            return VisibilityResult.UNKNOWN;
        }
        if (intersects(cameraMinX, cameraMinY, cameraMinZ,
                cameraMaxX, cameraMaxY, cameraMaxZ, targetBox)) {
            return VisibilityResult.UNKNOWN;
        }
        if (maxDistance > 0.0) {
            if (!Double.isFinite(maxDistance)) return VisibilityResult.UNKNOWN;
            if (distanceSqr(cameraMinX, cameraMinY, cameraMinZ,
                    cameraMaxX, cameraMaxY, cameraMaxZ, targetBox) > maxDistance * maxDistance) {
                return VisibilityResult.UNKNOWN;
            }
        }

        double cameraSizeX = cameraMaxX - cameraMinX;
        double cameraSizeY = cameraMaxY - cameraMinY;
        double cameraSizeZ = cameraMaxZ - cameraMinZ;
        double centerX = (cameraMinX + cameraMaxX) * 0.5;
        double centerY = (cameraMinY + cameraMaxY) * 0.5;
        double centerZ = (cameraMinZ + cameraMaxZ) * 0.5;
        boolean pointCamera = cameraSizeX <= 1.0e-9 && cameraSizeY <= 1.0e-9 && cameraSizeZ <= 1.0e-9;
        double insetX = Math.min(CORNER_INSET, cameraSizeX * 0.25);
        double insetY = Math.min(CORNER_INSET, cameraSizeY * 0.25);
        double insetZ = Math.min(CORNER_INSET, cameraSizeZ * 0.25);
        double lowX = cameraSizeX <= 1.0e-9 ? centerX : cameraMinX + insetX;
        double highX = cameraSizeX <= 1.0e-9 ? centerX : cameraMaxX - insetX;
        double lowY = cameraSizeY <= 1.0e-9 ? centerY : cameraMinY + insetY;
        double highY = cameraSizeY <= 1.0e-9 ? centerY : cameraMaxY - insetY;
        double lowZ = cameraSizeZ <= 1.0e-9 ? centerZ : cameraMinZ + insetZ;
        double highZ = cameraSizeZ <= 1.0e-9 ? centerZ : cameraMaxZ - insetZ;

        int xCount = axisSampleCount(targetBox.maxX - targetBox.minX);
        int yCount = axisSampleCount(targetBox.maxY - targetBox.minY);
        int zCount = axisSampleCount(targetBox.maxZ - targetBox.minZ);
        double xStep = xCount == 1 ? 0.0 : (targetBox.maxX - targetBox.minX) / xCount;
        double yStep = yCount == 1 ? 0.0 : (targetBox.maxY - targetBox.minY) / yCount;
        double zStep = zCount == 1 ? 0.0 : (targetBox.maxZ - targetBox.minZ) / zCount;
        double xMid = (targetBox.minX + targetBox.maxX) * 0.5;
        double yMid = (targetBox.minY + targetBox.maxY) * 0.5;
        double zMid = (targetBox.minZ + targetBox.maxZ) * 0.5;

        // The centre camera sample is tested first so open-space targets usually finish after one ray.
        int cameraCount = pointCamera ? 1 : 9;
        boolean unknown = false;
        for (int cameraIndex = 0; cameraIndex < cameraCount; cameraIndex++) {
            double cx;
            double cy;
            double cz;
            if (pointCamera || cameraIndex == 0) {
                cx = centerX;
                cy = centerY;
                cz = centerZ;
            } else {
                int corner = cameraIndex - 1;
                cx = (corner & 4) == 0 ? lowX : highX;
                cy = (corner & 2) == 0 ? lowY : highY;
                cz = (corner & 1) == 0 ? lowZ : highZ;
            }
            for (int yi = 0; yi < yCount; yi++) {
                double ty = yCount == 1 ? yMid : targetBox.minY + (yi + 0.5) * yStep;
                for (int zi = 0; zi < zCount; zi++) {
                    double tz = zCount == 1 ? zMid : targetBox.minZ + (zi + 0.5) * zStep;
                    for (int xi = 0; xi < xCount; xi++) {
                        double tx = xCount == 1 ? xMid : targetBox.minX + (xi + 0.5) * xStep;
                        RayOutcome outcome = traceRay(world, cx, cy, cz, tx, ty, tz);
                        if (outcome == RayOutcome.CLEAR) return VisibilityResult.VISIBLE;
                        if (outcome == RayOutcome.UNKNOWN) unknown = true;
                    }
                }
            }
        }
        return unknown ? VisibilityResult.UNKNOWN : VisibilityResult.OCCLUDED;
    }

    /**
     * Traces the segment between two points through opaque full cubes. The starting and
     * ending cells must be known transparent; any opaque cell strictly between them blocks
     * the ray. Unknown cells make the ray unknown unless a later opaque cell blocks it.
     */
    public static RayOutcome traceRay(OcclusionWorld world,
                                      double x0, double y0, double z0,
                                      double x1, double y1, double z1) {
        if (!validWorld(world) || !finite(x0, y0, z0) || !finite(x1, y1, z1)) {
            return RayOutcome.UNKNOWN;
        }
        int startX = floorBlock(x0);
        int startY = floorBlock(y0);
        int startZ = floorBlock(z0);
        int endX = floorBlock(x1);
        int endY = floorBlock(y1);
        int endZ = floorBlock(z1);
        if ((startX | startY | startZ | endX | endY | endZ) == Integer.MIN_VALUE) {
            return RayOutcome.UNKNOWN;
        }
        if (world.stateAt(startX, startY, startZ) != OcclusionWorld.CellState.TRANSPARENT
                || world.stateAt(endX, endY, endZ) != OcclusionWorld.CellState.TRANSPARENT) {
            return RayOutcome.UNKNOWN;
        }
        if (startX == endX && startY == endY && startZ == endZ) return RayOutcome.CLEAR;

        int startBrickX = floorBrick(x0 * 0.25);
        int startBrickY = floorBrick(y0 * 0.25);
        int startBrickZ = floorBrick(z0 * 0.25);
        int endBrickX = floorBrick(x1 * 0.25);
        int endBrickY = floorBrick(y1 * 0.25);
        int endBrickZ = floorBrick(z1 * 0.25);
        if ((startBrickX | startBrickY | startBrickZ | endBrickX | endBrickY | endBrickZ) == Integer.MIN_VALUE) {
            return RayOutcome.UNKNOWN;
        }

        double dx = x1 - x0;
        double dy = y1 - y0;
        double dz = z1 - z0;
        boolean sawUnknown = false;
        if (startBrickX == endBrickX && startBrickY == endBrickY && startBrickZ == endBrickZ) {
            BrickProbe probe = inspectBrick(world, startBrickX, startBrickY, startBrickZ,
                    x0, y0, z0, dx, dy, dz);
            return probe == BrickProbe.BLOCKED ? RayOutcome.BLOCKED
                    : probe == BrickProbe.UNKNOWN ? RayOutcome.UNKNOWN : RayOutcome.CLEAR;
        }

        // Hierarchical brick DDA (4x4x4 blocks): empty bricks skip all block work, full bricks
        // reject immediately, and only mixed bricks test their opaque block interiors.
        double scaledX = x0 * 0.25;
        double scaledY = y0 * 0.25;
        double scaledZ = z0 * 0.25;
        double scaledDx = dx * 0.25;
        double scaledDy = dy * 0.25;
        double scaledDz = dz * 0.25;
        int stepX = Double.compare(scaledDx, 0.0);
        int stepY = Double.compare(scaledDy, 0.0);
        int stepZ = Double.compare(scaledDz, 0.0);
        double tMaxX = boundaryTime(scaledX, startBrickX, scaledDx, stepX);
        double tMaxY = boundaryTime(scaledY, startBrickY, scaledDy, stepY);
        double tMaxZ = boundaryTime(scaledZ, startBrickZ, scaledDz, stepZ);
        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / scaledDx);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / scaledDy);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / scaledDz);

        int brickX = startBrickX;
        int brickY = startBrickY;
        int brickZ = startBrickZ;
        int maxSteps = (Math.abs(endBrickX - startBrickX)
                + Math.abs(endBrickY - startBrickY) + Math.abs(endBrickZ - startBrickZ)) * 2 + 16;
        for (int step = 0; step <= maxSteps; step++) {
            BrickProbe probe = inspectBrick(world, brickX, brickY, brickZ,
                    x0, y0, z0, dx, dy, dz);
            if (probe == BrickProbe.BLOCKED) return RayOutcome.BLOCKED;
            if (probe == BrickProbe.UNKNOWN) sawUnknown = true;
            if (brickX == endBrickX && brickY == endBrickY && brickZ == endBrickZ) {
                return sawUnknown ? RayOutcome.UNKNOWN : RayOutcome.CLEAR;
            }
            double next = Math.min(tMaxX, Math.min(tMaxY, tMaxZ));
            if (!(next <= 1.0 + TIE_EPSILON) || !Double.isFinite(next)) {
                return RayOutcome.UNKNOWN;
            }
            double tie = TIE_EPSILON * Math.max(1.0, Math.abs(next));
            boolean stepped = false;
            if (tMaxX <= next + tie) {
                brickX += stepX;
                tMaxX += tDeltaX;
                stepped = true;
            }
            if (tMaxY <= next + tie) {
                brickY += stepY;
                tMaxY += tDeltaY;
                stepped = true;
            }
            if (tMaxZ <= next + tie) {
                brickZ += stepZ;
                tMaxZ += tDeltaZ;
                stepped = true;
            }
            if (!stepped
                    || outside(brickX, startBrickX, endBrickX, stepX)
                    || outside(brickY, startBrickY, endBrickY, stepY)
                    || outside(brickZ, startBrickZ, endBrickZ, stepZ)) {
                return RayOutcome.UNKNOWN;
            }
        }
        return RayOutcome.UNKNOWN;
    }

    private enum BrickProbe {
        CLEAR,
        BLOCKED,
        UNKNOWN
    }

    private static BrickProbe inspectBrick(OcclusionWorld world,
                                           int brickX, int brickY, int brickZ,
                                           double originX, double originY, double originZ,
                                           double dx, double dy, double dz) {
        OcclusionWorld.BrickState state = world.brickState(brickX, brickY, brickZ);
        return switch (state) {
            case EMPTY -> BrickProbe.CLEAR;
            case FULL -> segmentHitsCubeInterior(originX, originY, originZ, dx, dy, dz,
                    brickX * 4.0, brickY * 4.0, brickZ * 4.0,
                    brickX * 4.0 + 4.0, brickY * 4.0 + 4.0, brickZ * 4.0 + 4.0)
                    ? BrickProbe.BLOCKED : BrickProbe.CLEAR;
            case UNKNOWN -> BrickProbe.UNKNOWN;
            case MIXED -> rayHitsBrickMask(world.brickMask(brickX, brickY, brickZ),
                    brickX, brickY, brickZ, originX, originY, originZ, dx, dy, dz)
                    ? BrickProbe.BLOCKED : BrickProbe.CLEAR;
        };
    }

    private static boolean rayHitsBrickMask(long mask,
                                            int brickX, int brickY, int brickZ,
                                            double originX, double originY, double originZ,
                                            double dx, double dy, double dz) {
        while (mask != 0L) {
            int bit = Long.numberOfTrailingZeros(mask);
            mask &= mask - 1L;
            int localX = bit & 3;
            int localZ = (bit >>> 2) & 3;
            int localY = (bit >>> 4) & 3;
            double minX = (double) ((brickX << 2) + localX);
            double minY = (double) ((brickY << 2) + localY);
            double minZ = (double) ((brickZ << 2) + localZ);
            if (segmentHitsCubeInterior(originX, originY, originZ, dx, dy, dz,
                    minX, minY, minZ, minX + 1.0, minY + 1.0, minZ + 1.0)) {
                return true;
            }
        }
        return false;
    }

    private static boolean segmentHitsCubeInterior(double originX, double originY, double originZ,
                                                   double dx, double dy, double dz,
                                                   double minX, double minY, double minZ,
                                                   double maxX, double maxY, double maxZ) {
        double tMin = 0.0;
        double tMax = 1.0;
        double a;
        double b;
        if (Math.abs(dx) < 1.0e-14) {
            if (originX <= minX || originX >= maxX) return false;
        } else {
            a = (minX - originX) / dx;
            b = (maxX - originX) / dx;
            if (a > b) { double swap = a; a = b; b = swap; }
            if (a > tMin) tMin = a;
            if (b < tMax) tMax = b;
            if (!(tMax > tMin + 1.0e-9)) return false;
        }
        if (Math.abs(dy) < 1.0e-14) {
            if (originY <= minY || originY >= maxY) return false;
        } else {
            a = (minY - originY) / dy;
            b = (maxY - originY) / dy;
            if (a > b) { double swap = a; a = b; b = swap; }
            if (a > tMin) tMin = a;
            if (b < tMax) tMax = b;
            if (!(tMax > tMin + 1.0e-9)) return false;
        }
        if (Math.abs(dz) < 1.0e-14) {
            if (originZ <= minZ || originZ >= maxZ) return false;
        } else {
            a = (minZ - originZ) / dz;
            b = (maxZ - originZ) / dz;
            if (a > b) { double swap = a; a = b; b = swap; }
            if (a > tMin) tMin = a;
            if (b < tMax) tMax = b;
        }
        return tMax > tMin + 1.0e-9;
    }

    private static int floorBrick(double coordinate) {
        if (coordinate < -30_000_000.0 || coordinate > 30_000_000.0) return Integer.MIN_VALUE;
        return (int) Math.floor(coordinate);
    }

    private static double boundaryTime(double origin, int cell, double delta, int step) {
        if (step == 0) return Double.POSITIVE_INFINITY;
        if (step > 0) return ((cell + 1.0) - origin) / delta;
        return (origin - cell) / -delta;
    }

    private static boolean outside(int coordinate, int start, int end, int step) {
        if (step > 0) return coordinate > end;
        if (step < 0) return coordinate < end;
        return coordinate != start;
    }

    private static int axisSampleCount(double size) {
        if (size <= 1.0e-6) return 1;
        int count = (int) Math.ceil(size / MIN_SAMPLE_SPACING);
        return Math.max(2, Math.min(MAX_SAMPLES_PER_AXIS, count));
    }

    private static boolean intersects(double minX, double minY, double minZ,
                                      double maxX, double maxY, double maxZ,
                                      AABB box) {
        return minX < box.maxX && maxX > box.minX
                && minY < box.maxY && maxY > box.minY
                && minZ < box.maxZ && maxZ > box.minZ;
    }

    private static double distanceSqr(double minX, double minY, double minZ,
                                      double maxX, double maxY, double maxZ,
                                      AABB box) {
        double dx = Math.max(Math.max(minX - box.maxX, box.minX - maxX), 0.0);
        double dy = Math.max(Math.max(minY - box.maxY, box.minY - maxY), 0.0);
        double dz = Math.max(Math.max(minZ - box.maxZ, box.minZ - maxZ), 0.0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static boolean validWorld(OcclusionWorld world) {
        return world != null && world != OcclusionWorld.EMPTY;
    }

    private static boolean validBox(AABB box) {
        return box != null
                && finite(box.minX, box.minY, box.minZ)
                && finite(box.maxX, box.maxY, box.maxZ)
                && box.minX <= box.maxX && box.minY <= box.maxY && box.minZ <= box.maxZ;
    }

    private static boolean finite(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    private static int floorBlock(double coordinate) {
        if (coordinate < -30_000_000.0 || coordinate > 30_000_000.0) return Integer.MIN_VALUE;
        return (int) Math.floor(coordinate);
    }
}
