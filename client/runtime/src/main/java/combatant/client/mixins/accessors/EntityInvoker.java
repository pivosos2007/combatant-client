/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityInvoker {

    @Invoker("collectCollidersIgnoringWorldBorder")
    static List<VoxelShape> combatant$collectStepColliders(Entity actor, Level level,
                                                           List<VoxelShape> entities, AABB area) {
        throw new AssertionError();
    }

    @Invoker("collectCandidateStepUpHeights")
    static float[] combatant$collectStepHeights(AABB box, List<VoxelShape> shapes,
                                                float stepHeight, float clippedY) {
        throw new AssertionError();
    }

    @Invoker("collideWithShapes")
    static Vec3 combatant$collideWithShapes(Vec3 movement, AABB box, List<VoxelShape> shapes) {
        throw new AssertionError();
    }

    @Invoker("getInputVector")
    static Vec3 combatant$movementInputToVelocity(Vec3 movementInput, float speed, float yaw) {
        throw new AssertionError();
    }
}
