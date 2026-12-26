/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Camera-facing visibility for sign text sides. The predicates are conservative: unknown sign
 * shapes remain visible, and only a camera strictly behind the rendered text plane skips it.
 * Geometry adapted from MoreCulling's wall/standing sign culling (GPL-3.0-only).
 */
public final class SignTextCulling {
    private static final double ONE_SIGN_ROTATION = Math.PI / 8.0;

    private SignTextCulling() {
    }

    public static boolean shouldCull(BlockState state, BlockPos pos, boolean front, Vec3 cameraPos) {
        if (state == null || pos == null || cameraPos == null) return false;
        if (state.hasProperty(WallSignBlock.FACING)) {
            Direction facing = state.getValue(WallSignBlock.FACING);
            Vec3 faceCenter = Vec3.atCenterOf(pos)
                    .subtract(facing.getStepX() * 0.39, 0.0, facing.getStepZ() * 0.39);
            return !wallTextVisible(facing, faceCenter, cameraPos);
        }
        if (state.hasProperty(StandingSignBlock.ROTATION)) {
            int rotation = state.getValue(StandingSignBlock.ROTATION);
            return !standingTextVisible(rotation, Vec3.atCenterOf(pos), cameraPos, front);
        }
        return false;
    }

    public static boolean wallTextVisible(Direction facing, Vec3 faceCenter, Vec3 cameraPos) {
        if (facing == null || faceCenter == null || cameraPos == null) return true;
        return switch (facing) {
            case NORTH -> cameraPos.z <= faceCenter.z;
            case SOUTH -> cameraPos.z >= faceCenter.z;
            case WEST -> cameraPos.x <= faceCenter.x;
            case EAST -> cameraPos.x >= faceCenter.x;
            default -> true;
        };
    }

    public static boolean standingTextVisible(int rotation, Vec3 signCenter, Vec3 cameraPos, boolean front) {
        if (signCenter == null || cameraPos == null) return true;
        double angle = rotation * ONE_SIGN_ROTATION;
        return front
                ? !isBehindLine(angle, signCenter, cameraPos)
                : !isBehindLine(angle, cameraPos, signCenter);
    }

    public static boolean isBehindLine(double angle, Vec3 linePos, Vec3 pos) {
        double dx = pos.x() - linePos.x();
        double dz = pos.z() - linePos.z();
        if (!Double.isFinite(dx) || !Double.isFinite(dz) || !Double.isFinite(angle)) return false;
        // Signed side of the oriented text plane; positive is the front half-plane.
        double side = Math.cos(angle) * dz - Math.sin(angle) * dx;
        return side < 0.0;
    }
}
