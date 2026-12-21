/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.appleskin;

import combatant.client.compat.appleskin.FoodHudOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class FoodHudMixin {
    @Inject(method = "extractFood", at = @At("HEAD"))
    private void combatant$renderFoodPre(GuiGraphicsExtractor context, Player player, int top, int right,
                                        CallbackInfo ci) {
        FoodHudOverlay.INSTANCE.onPreRenderFood(context, player, top, right);
    }

    @Inject(method = "extractFood", at = @At("RETURN"))
    private void combatant$renderFoodPost(GuiGraphicsExtractor context, Player player, int top, int right,
                                         CallbackInfo ci) {
        FoodHudOverlay.INSTANCE.onPostRenderFood(context, player, top, right);
    }

    @Inject(method = "extractHearts", at = @At("RETURN"))
    private void combatant$renderHealthPost(GuiGraphicsExtractor context, Player player, int left, int top,
                                           int lines, int regeneratingHeartIndex, float maxHealth, int lastHealth,
                                           int health, int absorption, boolean blinking, CallbackInfo ci) {
        FoodHudOverlay.INSTANCE.onPostRenderHealth(context, player, left, top, lines, regeneratingHeartIndex,
                maxHealth, lastHealth, health, absorption, blinking);
    }
}
