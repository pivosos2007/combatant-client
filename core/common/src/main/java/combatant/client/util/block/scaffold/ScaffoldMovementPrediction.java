/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.block.scaffold;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Predicts supported foot positions along a scaffold placement line using
 * the player's collision dimensions and recent placement offsets.
 * Cached placement offsets belong to this instance and are cleared by {@link #reset()}.
 */
public final class ScaffoldMovementPrediction {

    private static final int MAX_PLACEMENT_OFFSETS = 4;
    private final ArrayDeque<Vec3> lastPlacementOffsets = new ArrayDeque<>();

    private static Vec3 rotateY(Vec3 vec, float angle) {
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        double x = vec.x * cos + vec.z * sin;
        double z = vec.z * cos - vec.x * sin;
        return new Vec3(x, vec.y, z);
    }

    /** Checks current support without interpreting movement input in a second yaw space. */
    private static boolean hasCurrentSupport(LocalPlayer player) {
        EntityDimensions dimensions = player.getDimensions(player.getPose());
        AABB hitbox = dimensions.makeBoundingBox(player.position())
                .inflate(-0.05, 0.0, -0.05)
                .move(0.0, -0.55, 0.0);
        return player.level().getBlockCollisions(player, hitbox).iterator().hasNext();
    }

    private static Vec3 findEdgeCollision(LocalPlayer player, Vec3 from, Vec3 to, float allowedDropDown) {
        return findEdgeExit(collectCollisionBoundingBoxes(player, from, to, allowedDropDown), from, to);
    }

    /**
     * Finds the end of continuous support along the finite segment from {@code from} to {@code to}.
     * Touching intervals form one support chain; a gap ends it even if another box lies farther ahead.
     * Returns null if the segment is fully supported or has zero length. Does not modify the input list.
     */
    static Vec3 findEdgeExit(List<AABB> boundingBoxes, Vec3 from, Vec3 to) {
        Vec3 delta = to.subtract(from);
        if (delta.lengthSqr() == 0.0) return null;

        List<SupportInterval> intervals = new ArrayList<>();
        double[] span = new double[2];
        for (AABB box : boundingBoxes) {
            span[0] = 0.0;
            span[1] = 1.0;
            if (clipAxis(from.x, delta.x, box.minX, box.maxX, span)
                    && clipAxis(from.y, delta.y, box.minY, box.maxY, span)
                    && clipAxis(from.z, delta.z, box.minZ, box.maxZ, span)) {
                intervals.add(new SupportInterval(span[0], span[1]));
            }
        }
        intervals.sort(Comparator.comparingDouble(SupportInterval::start));

        double covered = 0.0;
        for (SupportInterval interval : intervals) {
            if (interval.start() > covered) break;
            covered = Math.max(covered, interval.end());
            if (covered >= 1.0) return null;
        }
        return from.add(delta.scale(covered));
    }

    /** Clips the normalized segment to a box slab; stationary axes retain AABB's half-open bounds. */
    private static boolean clipAxis(double origin, double direction, double min, double max, double[] span) {
        if (direction == 0.0) return origin >= min && origin < max;
        double first = (min - origin) / direction;
        double second = (max - origin) / direction;
        span[0] = Math.max(span[0], Math.min(first, second));
        span[1] = Math.min(span[1], Math.max(first, second));
        return span[0] <= span[1];
    }

    private record SupportInterval(double start, double end) {}

    private static List<AABB> collectCollisionBoundingBoxes(
            LocalPlayer player,
            Vec3 from,
            Vec3 to,
            float allowedDropDown
    ) {
        EntityDimensions dimensions = player.getDimensions(player.getPose());
        AABB fromBox = dimensions.makeBoundingBox(from);
        AABB toBox = dimensions.makeBoundingBox(to);
        AABB unionBox = fromBox.minmax(toBox);

        BlockPos fromBlockPos = BlockPos.containing(
                unionBox.minX - 0.3 - 1.0E-7,
                unionBox.minY - allowedDropDown - 1.0E-7,
                unionBox.minZ - 0.3 - 1.0E-7
        );
        BlockPos toBlockPos = BlockPos.containing(
                unionBox.maxX + 0.3 + 1.0E-7,
                unionBox.minY + 1.0E-7,
                unionBox.maxZ + 0.3 + 1.0E-7
        );

        double halfWidth = (fromBox.maxX - fromBox.minX) * 0.5;
        List<AABB> foundBoxes = new ArrayList<>();
        for (int x = fromBlockPos.getX(); x <= toBlockPos.getX(); x++) {
            for (int y = fromBlockPos.getY(); y <= toBlockPos.getY(); y++) {
                for (int z = fromBlockPos.getZ(); z <= toBlockPos.getZ(); z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    var state = player.level().getBlockState(pos);
                    var collisionShape = state.getCollisionShape(player.level(), pos);
                    for (AABB boundingBox : collisionShape.toAabbs()) {
                        AABB adjustedBox = new AABB(
                                boundingBox.minX - halfWidth,
                                boundingBox.minY - 1.0,
                                boundingBox.minZ - halfWidth,
                                boundingBox.maxX + halfWidth,
                                boundingBox.maxY + allowedDropDown + 0.05,
                                boundingBox.maxZ + halfWidth
                        ).move(pos);

                        foundBoxes.add(adjustedBox);
                    }
                }
            }
        }

        return foundBoxes;
    }

    public void reset() {
        lastPlacementOffsets.clear();
    }

    public void onPlace(ScaffoldLine optimalLine, Vec3 lastFallOffPosition, Vec3 playerPosition) {
        if (optimalLine == null || lastFallOffPosition == null || playerPosition == null) return;

        float lineDirAngle = (float) Math.atan2(optimalLine.direction().z, optimalLine.direction().x);
        // The learned offset is horizontal. Vertical target selection belongs to Scaffold's mode policy.
        Vec3 delta = playerPosition.subtract(lastFallOffPosition);
        Vec3 unrotatedOffset = rotateY(new Vec3(delta.x, 0.0, delta.z), lineDirAngle);

        lastPlacementOffsets.addLast(unrotatedOffset);
        while (lastPlacementOffsets.size() > MAX_PLACEMENT_OFFSETS) {
            lastPlacementOffsets.removeFirst();
        }
    }

    public Vec3 getPredictedPlacementPos(LocalPlayer player, ScaffoldLine optimalLine) {
        if (player == null || optimalLine == null) return null;
        if (!hasCurrentSupport(player)) {
            return null;
        }

        Vec3 fallOffPoint = getFallOffPositionOnLine(player, optimalLine);
        if (fallOffPoint == null) return null;

        Vec3 avg = getAveragePlacementOffset();
        if (avg == null) {
            return fallOffPoint;
        }

        float lineDirAngle = (float) Math.atan2(optimalLine.direction().z, optimalLine.direction().x);
        return fallOffPoint.add(rotateY(avg, -lineDirAngle));
    }

    public Vec3 getFallOffPositionOnLine(LocalPlayer player, ScaffoldLine optimalLine) {
        if (player == null || optimalLine == null) return null;

        // Walk along the line's direction from where the player actually is. Projecting him onto the line first put
        // the predicted edge on the line itself, half a block off his real path when he is not held on the line
        // (diagonal bridging without stabilize movement).
        Vec3 fromLine = player.position().add(0.0, -0.1, 0.0);
        Vec3 toLine = fromLine.add(optimalLine.direction().normalize().scale(3.0));

        Vec3 edgeCollision = findEdgeCollision(player, fromLine, toLine, 0.5f);
        return edgeCollision != null ? new Vec3(edgeCollision.x, player.getY(), edgeCollision.z) : null;
    }

    private Vec3 getAveragePlacementOffset() {
        if (lastPlacementOffsets.isEmpty()) return null;

        Vec3 sum = Vec3.ZERO;
        for (Vec3 offset : lastPlacementOffsets) {
            sum = sum.add(offset);
        }
        return sum.scale(1.0 / lastPlacementOffsets.size());
    }
}
