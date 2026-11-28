/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.appleskin;

import combatant.client.compat.appleskin.AppleSkinIntegration;
import combatant.client.features.gui.hud.nondraggable.impl.SurvivalBars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import squeek.appleskin.client.HUDOverlayHandler;
import squeek.appleskin.api.event.HUDOverlayEvent;

@Mixin(value = HUDOverlayHandler.class, remap = false)
public abstract class AppleSkinHudMixin {
    @Inject(method = "drawHealthOverlay(Lsqueek/appleskin/api/event/HUDOverlayEvent$HealthRestored;Lnet/minecraft/client/Minecraft;FI)V",
            at = @At("HEAD"), cancellable = true)
    private void combatant$captureHealthPreview(HUDOverlayEvent.HealthRestored event, Minecraft mc,
                                                 float alpha, int ticks, CallbackInfo ci) {
        if (AppleSkinIntegration.capturingHealth()) {
            AppleSkinIntegration.captureHealth(event, alpha);
            ci.cancel();
        }
    }

    @Inject(method = "onRenderHealth", at = @At("HEAD"), cancellable = true)
    private void combatant$skipDuplicateHealth(GuiGraphicsExtractor context, Player player,
                                                int x, int y, int lines, int regeneration, float maxHealth,
                                                int lastHealth, int health, int absorption, boolean blinking,
                                                CallbackInfo ci) {
        if (!AppleSkinIntegration.capturingHealth() && player instanceof LocalPlayer local
                && SurvivalBars.replacesHealth(Minecraft.getInstance(), local)) ci.cancel();
    }

    @Inject(method = "onClientTick", at = @At("HEAD"))
    private void combatant$syncConfig(CallbackInfo ci) {
        AppleSkinIntegration.syncConfig();
    }
}
