/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.util.world.observation.BlockShapeCacheEpoch;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateCacheMixin {
    @Inject(method = "initCache()V", at = @At("HEAD"))
    private void combatant$beginShapeCacheUpdate(CallbackInfo ci) {
        BlockShapeCacheEpoch.beginUpdate();
    }

    @Inject(method = "initCache()V", at = @At("RETURN"))
    private void combatant$endShapeCacheUpdate(CallbackInfo ci) {
        BlockShapeCacheEpoch.endUpdate();
    }
}
