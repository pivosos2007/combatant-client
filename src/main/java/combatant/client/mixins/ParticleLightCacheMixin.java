/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.render.engine.light.ParticleLightCache;
import combatant.client.render.engine.light.ParticleLightQueryPosition;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Deduplicates packed particle light lookups within the tick-scoped particle light cache. */
@Mixin(Particle.class)
public abstract class ParticleLightCacheMixin {
    @WrapOperation(
            method = "getLightCoords(F)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/BlockPos;containing(DDD)Lnet/minecraft/core/BlockPos;"
            )
    )
    private BlockPos combatant$reuseLightQueryPosition(double x, double y, double z,
                                                       Operation<BlockPos> original) {
        return ParticleLightQueryPosition.at(x, y, z);
    }

    @WrapOperation(
            method = "getLightCoords(F)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/LightCoordsUtil;" +
                            "getLightCoords(Lnet/minecraft/world/level/BlockAndLightGetter;" +
                            "Lnet/minecraft/core/BlockPos;)I"
            )
    )
    private int combatant$cachedParticleLight(BlockAndLightGetter level, BlockPos position,
                                               Operation<Integer> original) {
        ParticleLightCache cache = ParticleLightCache.shared();
        long key = position.asLong();
        int cached = cache.get(level, key);
        if (cached != ParticleLightCache.MISSING) return cached;
        int computed = original.call(level, position);
        cache.put(level, key, computed);
        return computed;
    }
}
