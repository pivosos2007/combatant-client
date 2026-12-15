/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.common.BaseGpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BaseGpuTexture.class)
public abstract class BaseGpuTextureMixin {
    @Shadow public abstract int getMipLevels();

    // RenderPearl 26.3 shifts each base dimension without clamping. A valid level of a
    // rectangular pyramid (e.g. 8x2 at mip 2) reports zero on the shorter axis, breaking
    // upload/copy validation on both backends. Correct the shared accessor at RETURN;
    // invalid mip indices retain their original behavior.
    @Inject(method = {"getWidth(I)I", "getHeight(I)I"}, at = @At("RETURN"), cancellable = true, require = 2)
    private void combatant$fixRectangularMipExtent(int mip, CallbackInfoReturnable<Integer> cir) {
        if (mip > 0 && mip < getMipLevels() && cir.getReturnValueI() == 0) cir.setReturnValue(1);
    }
}
