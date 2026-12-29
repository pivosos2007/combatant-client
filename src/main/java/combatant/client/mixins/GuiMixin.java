/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import combatant.client.features.gui.hud.nondraggable.impl.CustomBar;
import combatant.client.features.gui.hud.nondraggable.impl.BetterTooltips;
import combatant.client.features.gui.hud.nondraggable.impl.DebugHudReplacement;
import combatant.client.features.gui.hud.nondraggable.impl.DynamicIsland;
import combatant.client.features.gui.preview.VisualPreviewRenderer;
import combatant.client.features.gui.preview.VisualPreviewRuntime;
import combatant.client.features.gui.preview.VisualPreviewScreen;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {

    @WrapMethod(method = "tick")
    private void combatant$clientViewTick(Operation<Void> original) {
        InventorySwap.INSTANCE.beginClientView();
        try {
            original.call();
        } finally {
            InventorySwap.INSTANCE.endClientView();
        }
    }

    @Unique
    private static void combatant$extractCustomBarHeads(GuiGraphicsExtractor drawContext, DeltaTracker tickCounter) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        if (ClientScreen.current() != null) return;

        CustomBar bar = CustomBar.get();
        if (bar == null || !bar.isHudBarEnabled() || !bar.isHotbarXpBarEnabled()) return;
        if (CustomBar.shouldUseJumpBar(mc) || !CustomBar.shouldUseLocator(mc, bar)) return;

        CombatantRenderSystem.ensureFrameContext();
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.SCREEN_TOP)) {
            UiDeferredScheduler.withLayer(UiLayer.AFTER_VANILLA_GUI, () -> {
                CustomBar.renderLocatorHeads(drawContext, tickCounter, mc);
                CombatantRenderSystem.ui().drawContext().endLayer();
            });
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void combatant$beginDebugHudFrame(DeltaTracker tickCounter, boolean renderLevel,
                                             boolean renderScreens, CallbackInfo ci) {
        DebugHudReplacement.beginExtractFrame();
    }

    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;applyCursor(Lcom/mojang/blaze3d/platform/Window;)V"
            )
    )
    private void combatant$extractTopLayer(DeltaTracker tickCounter, boolean renderLevel, boolean renderScreens, CallbackInfo ci,
                                           @Local(ordinal = 0) GuiGraphicsExtractor drawContext) {
        if (drawContext == null) {
            return;
        }

        drawContext.nextStratum();
        combatant$extractCustomBarHeads(drawContext, tickCounter);
        VisualPreviewRenderer.renderTopLayer(drawContext, tickCounter.getGameTimeDeltaTicks());
        DynamicIsland.renderScreenOverlay(drawContext, tickCounter.getGameTimeDeltaTicks());
        DebugHudReplacement.renderTopLayer(drawContext);
        BetterTooltips.extractFoodTooltip(drawContext);
    }
}
