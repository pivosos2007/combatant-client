/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.block.interaction;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class LiquidPlacementRaycast {
    private LiquidPlacementRaycast() { }

    public static BlockHitResult trace(BlockGetter world, Vec3 eyes, Vec3 direction, double range,
                                       CollisionContext context, AABB playerBounds) {
        Vec3 end = eyes.add(direction.scale(Math.max(0.0, range)));
        BlockHitResult block = world.clip(new ClipContext(
                eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, context));
        BlockPos eyePos = BlockPos.containing(eyes);
        var eyeFluid = world.getFluidState(eyePos);
        boolean submerged = !eyeFluid.isEmpty()
                && eyes.y < eyePos.getY() + eyeFluid.getHeight(world, eyePos);

        BlockHitResult candidate;
        if (submerged) {
            if (block.getType() == HitResult.Type.BLOCK) return block;
            BlockPos destination = BlockPos.containing(end);
            var fluid = world.getFluidState(destination);
            if (fluid.isEmpty() || end.y >= destination.getY() + fluid.getHeight(world, destination)
                    || !world.getBlockState(destination).canBeReplaced()) return block;
            // Fluid clipping from submerged eyes hits the camera's own cell.
            // Only the terminal cell supplies a synthetic placement surface.
            candidate = fluid.getShape(world, destination).clip(eyes, end, destination);
        } else {
            candidate = world.clip(new ClipContext(
                    eyes, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, context));
        }
        if (candidate == null || candidate.getType() != HitResult.Type.BLOCK) return block;
        BlockPos pos = candidate.getBlockPos();
        if (!world.getFluidState(pos).isEmpty() && world.getBlockState(pos).canBeReplaced()
                && new AABB(pos).intersects(playerBounds)) return block;
        return candidate;
    }
}
