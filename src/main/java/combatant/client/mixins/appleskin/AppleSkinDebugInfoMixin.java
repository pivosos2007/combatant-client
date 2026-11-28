/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.appleskin;

import combatant.client.compat.appleskin.AppleSkinIntegration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import squeek.appleskin.client.DebugInfoHudEntry;

@Mixin(value = DebugInfoHudEntry.class, remap = false)
public abstract class AppleSkinDebugInfoMixin {
    @Inject(method = "display", at = @At("HEAD"), cancellable = true)
    private void combatant$gateDebugInfo(CallbackInfo ci) {
        if (!AppleSkinIntegration.showDebugInfo()) ci.cancel();
    }
}
