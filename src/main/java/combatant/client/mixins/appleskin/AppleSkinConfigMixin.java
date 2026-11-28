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
import squeek.appleskin.ModConfig;

@Mixin(value = ModConfig.class, remap = false)
public abstract class AppleSkinConfigMixin {
    @Inject(method = "init", at = @At("HEAD"), cancellable = true)
    private static void combatant$initializeConfig(CallbackInfo ci) {
        // The bundled jar has no AutoConfig classes; Combatant owns persistence and GUI.
        ModConfig.INSTANCE = new ModConfig();
        AppleSkinIntegration.syncConfig();
        ci.cancel();
    }

    @Inject(method = {"load", "save"}, at = @At("HEAD"), cancellable = true)
    private void combatant$useCombatantConfig(CallbackInfo ci) {
        AppleSkinIntegration.syncConfig();
        ci.cancel();
    }
}
