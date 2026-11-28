/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.geardiff;

import com.fnt.geardiff.GearDiffConfig;
import combatant.client.config.subsystem.GearDiffSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GearDiffConfig.class, remap = false)
public abstract class GearDiffConfigMixin {
    @Inject(method = "load", at = @At("HEAD"), cancellable = true)
    private static void combatant$ownPersistence(CallbackInfo ci) {
        ci.cancel();
    }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private static void combatant$liveSettings(CallbackInfoReturnable<GearDiffConfig> cir) {
        cir.setReturnValue(GearDiffSettings.get().nativeConfig());
    }
}
