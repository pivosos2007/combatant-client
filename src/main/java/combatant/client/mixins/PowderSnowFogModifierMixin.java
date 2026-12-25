/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.WorldTweaks;
import combatant.client.render.fog.FogControlPolicy;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.PowderedSnowFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = PowderedSnowFogEnvironment.class, priority = 1200)
public class PowderSnowFogModifierMixin {

    @Inject(method = "setupFog", at = @At("HEAD"), cancellable = true)
    private void combatant$noPowderFog(FogData data,
                                       Camera camera,
                                       ClientLevel world,
                                       float viewDistance,
                                       DeltaTracker tickCounter,
                                       CallbackInfo ci) {
        WorldTweaks module = Modules.get(WorldTweaks.class);
        if (module == null) return;
        FogControlPolicy.LiquidRoute route = FogControlPolicy.liquidRoute(
                module.isFogControlEnabled(), module.isFogModifyEnabled(), module.disablePowderSnowFog());
        if (route == FogControlPolicy.LiquidRoute.DISABLE) {
            FogControlPolicy.disableLiquidFog(data, viewDistance);
            ci.cancel();
        } else if (route == FogControlPolicy.LiquidRoute.MODIFY) {
            module.applyFogOverride(data);
            ci.cancel();
        }
    }
}
