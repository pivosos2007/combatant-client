/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.gui.hud.nondraggable.impl.tab.CustomTabList;
import combatant.client.features.gui.hud.nondraggable.impl.tab.TabListVisibility;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.BetterMinecraft;
import combatant.client.runtime.RuntimeGate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.util.Util;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Shadow @Final private Minecraft minecraft;
    @Unique private final TabListVisibility combatant$tabVisibility = new TabListVisibility();
    @Unique private boolean combatant$tabAnimated;
    @Unique private float combatant$tabPresence;

    @Inject(
            method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$extractCustomTabList(GuiGraphicsExtractor context,
                                                int width,
                                                Scoreboard scoreboard,
                                                Objective objective,
                                                CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        if (!CustomTabList.shouldReplaceVanilla()) return;
        CustomTabList.renderVanillaTabStratum(context, width);
        ci.cancel();
    }

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean combatant$keepTabStratumDuringExit(KeyMapping key, Operation<Boolean> original) {
        boolean down = original.call(key);
        BetterMinecraft module = Modules.get(BetterMinecraft.class);
        combatant$tabAnimated = RuntimeGate.canRunHud() && module != null
                && module.isTabAnimationEnabled() && !CustomTabList.shouldReplaceVanilla();
        if (!combatant$tabAnimated) {
            combatant$tabVisibility.reset();
            combatant$tabPresence = down ? 1f : 0f;
            return down;
        }
        var level = minecraft.level;
        var connection = minecraft.getConnection();
        boolean eligible = level != null && connection != null && minecraft.player != null
                && (!minecraft.isLocalServer() || connection.getListedOnlinePlayers().size() > 1
                || level.getScoreboard().getDisplayObjective(DisplaySlot.LIST) != null);
        if (!eligible) {
            combatant$tabVisibility.reset();
            combatant$tabPresence = down ? 1f : 0f;
            return down;
        }
        combatant$tabPresence = combatant$tabVisibility.update(down, true, Util.getMillis(), level, connection);
        // Only this HUD extraction branch outlives the key release; input state remains untouched.
        return down || combatant$tabPresence > 0f;
    }

    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V"))
    private void combatant$extractAnimatedTab(PlayerTabOverlay overlay, GuiGraphicsExtractor context,
                                                int width, Scoreboard scoreboard, Objective objective,
                                                Operation<Void> original) {
        if (!combatant$tabAnimated || CustomTabList.shouldReplaceVanilla() || combatant$tabPresence >= 1f) {
            original.call(overlay, context, width, scoreboard, objective);
            return;
        }
        if (combatant$tabPresence <= 0f) return;
        var pose = context.pose();
        pose.pushMatrix();
        try {
            pose.translate(0f, -8f * (1f - combatant$tabPresence));
            pose.scale(1f, Math.max(0.001f, combatant$tabPresence));
            original.call(overlay, context, width, scoreboard, objective);
        } finally {
            pose.popMatrix();
        }
    }
}
