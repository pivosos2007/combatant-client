/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.combat.instacart;

import combatant.client.util.world.ExplosionDamageUtil;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class InstaCartPlanner {
    private static final float MIN_EXPLOSION_POWER = 4.0f;
    private static final double CART_WIDTH = 0.98;
    private static final double CART_HEIGHT = 0.70;

    private InstaCartPlanner() { }

    public static float estimatedSelfDamage(LocalPlayer player, Vec3 explosion, double impactSpeed, int selfPredictTicks) {
        float power = MIN_EXPLOSION_POWER + (float) (1.5 * Math.min(impactSpeed, 5.0));
        return ExplosionDamageUtil.getExplosionDamage(player, explosion, power, selfPredictTicks, false);
    }

    private static Vec3 cartSpawnPoint(ClientLevel level, BlockPos rail) {
        BlockState state = level.getBlockState(rail);
        double slope = state.getBlock() instanceof BaseRailBlock baseRail
                && state.getValue(baseRail.getShapeProperty()).isSlope() ? 0.5 : 0.0;
        return new Vec3(rail.getX() + 0.5, rail.getY() + 0.0625 + slope, rail.getZ() + 0.5);
    }

    public static AABB cartBox(ClientLevel level, BlockPos rail) {
        Vec3 pos = cartSpawnPoint(level, rail);
        return new AABB(pos.x - CART_WIDTH / 2.0, pos.y, pos.z - CART_WIDTH / 2.0,
                pos.x + CART_WIDTH / 2.0, pos.y + CART_HEIGHT, pos.z + CART_WIDTH / 2.0);
    }

}
