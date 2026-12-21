/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Food overlay hooks adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.compat.appleskin.AppleSkinIntegration;
import combatant.client.compat.appleskin.FoodHudOverlay;
import combatant.client.events.Events;
import combatant.client.events.impl.PvpOverlayEvent;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.draggable.impl.Potions;
import combatant.client.features.gui.hud.draggable.impl.Scoreboard;
import combatant.client.features.gui.hud.nondraggable.impl.CustomBar;
import combatant.client.features.gui.hud.nondraggable.impl.SurvivalBars;
import combatant.client.features.gui.hud.nondraggable.impl.CustomHotbar;
import combatant.client.features.gui.hud.nondraggable.impl.SwapTooltip;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.MessageFilter;
import combatant.client.features.module.modules.visuals.Crosshair;
import combatant.client.features.module.modules.visuals.ItemHighlight;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.mixininterface.IGuiGraphics;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.item.IllegalItemUtil;
import combatant.client.util.item.RarityColorUtil;
import combatant.client.util.item.TopEnchantUtil;
import combatant.client.util.player.inventory.InventorySlotLocks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMixin {

    @Shadow
    private int toolHighlightTimer;
    @Shadow
    private net.minecraft.world.item.ItemStack lastToolHighlight;
    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private static void combatant$renderCustomBarOnly(GuiGraphicsExtractor ctx,
                                                      DeltaTracker tickCounter,
                                                      Minecraft mc,
                                                      CustomBar bar) {
        CombatantRenderSystem.ensureFrameContext();
        boolean useJump = CustomBar.shouldUseJumpBar(mc);
        boolean useLocator = !useJump && CustomBar.shouldUseLocator(mc, bar);
        boolean drawXp = !useJump && !useLocator;

        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.HUD_MAIN)) {
            UiDeferredScheduler.withLayer(COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER, () -> {
                ViewportContext.beginUnscaled(ctx);
                CombatantRenderSystem.ui().drawContext().beginLayer();
                if (drawXp) {
                    CustomBar.renderXpBarBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                if (useJump) {
                    CustomBar.renderJumpBarBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                if (useLocator) {
                    CustomBar.renderLocatorBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                CombatantRenderSystem.ui().drawContext().endLayer();
                ViewportContext.end(ctx);

                if (drawXp) {
                    CustomBar.renderXpBarText(ctx, mc);
                }
            });
            combatant$appendVanillaHudReplacementMarker(ctx);
        }
    }

    @Unique
    private static final UiLayer COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER =
            UiLayer.HUD_AFTER_MISC_OVERLAYS;

    @Unique
    private static void combatant$appendVanillaHudReplacementMarker(GuiGraphicsExtractor ctx) {
        if (!(ctx instanceof IGuiGraphics graphics)
                || !combatant.client.render.engine.renderer.ui.UiDeferredScheduler.markNewHudWork(
                        COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER)) return;
        ctx.nextStratum();
        graphics.combatant$addDeferredHudMarker(COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER);
        ctx.nextStratum();
    }

    @Unique
    private static int argbFrom(float[] rgba) {
        if (rgba == null || rgba.length < 3) return 0xFFFFFFFF;
        float r = rgba[0], g = rgba[1], b = rgba[2];
        float a = rgba.length > 3 ? rgba[3] : 1f;
        int ai = (int) (a * 255) & 0xFF;
        int ri = (int) (r * 255) & 0xFF;
        int gi = (int) (g * 255) & 0xFF;
        int bi = (int) (b * 255) & 0xFF;
        return (ai << 24) | (ri << 16) | (gi << 8) | bi;
    }

    @Inject(
            method = "displayScoreboardSidebar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/scores/Objective;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$hideScoreboardSidebar(GuiGraphicsExtractor context, Objective objective, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        NoRender noRender = Modules.get(NoRender.class);
        if ((noRender != null && noRender.hideScoreboard()) || Scoreboard.shouldReplaceVanilla()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setOverlayMessage(Lnet/minecraft/network/chat/Component;Z)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$filterOverlayMessage(net.minecraft.network.chat.Component message, boolean tinted, CallbackInfo ci) {
        if (Events.BUS.hasListeners(PvpOverlayEvent.class)) {
            Events.BUS.post(new PvpOverlayEvent(message, tinted));
        }
        if (RuntimeGate.isPanic()) return;
        MessageFilter messageFilter = Modules.get(MessageFilter.class);
        if (messageFilter != null && messageFilter.shouldHideHud(message)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "extractEffects(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$hideVanillaPotions(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;
        if (!DraggableHudElementRegistry.isEnabled(Potions.class)) return;
        if (mc.player.getActiveEffects().isEmpty()) return;
        ci.cancel();
    }

    @Inject(
            method = "extractCrosshair(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$replaceCrosshair(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        Crosshair crosshair = Modules.get(Crosshair.class);
        if (crosshair != null && crosshair.shouldHideVanilla()) {
            ci.cancel();
        }
    }

    @Inject(
            method = "extractVignette(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$killVignette(GuiGraphicsExtractor context, Entity entity, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        // Completely remove vanilla vignette post-processing
        ci.cancel();
    }

    @Inject(method = "extractSlot(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/client/DeltaTracker;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V",
            at = @At("HEAD"))
    private void combatant$vanillaHotbarHighlight(GuiGraphicsExtractor graphics, int x, int y,
                                                 DeltaTracker delta, Player player,
                                                 net.minecraft.world.item.ItemStack stack, int seed, CallbackInfo ci) {
        int color = ItemHighlight.color(stack, ItemHighlight.Surface.HOTBAR);
        if (color != 0) graphics.fill(x, y, x + 16, y + 16, color);
    }

    // Render the lock in the actual offhand location, never based on an item seed.
    @Inject(method = "extractItemHotbar", at = @At("TAIL"))
    private void combatant$offhandSlotLockOverlay(GuiGraphicsExtractor ctx, DeltaTracker delta, CallbackInfo ci) {
        Player player = minecraft.player;
        if (player == null || player.getOffhandItem().isEmpty()
                || !InventorySlotLocks.isLocked(InventorySlotLocks.OFFHAND)) return;

        int center = ctx.guiWidth() / 2;
        int x = player.getMainArm().getOpposite() == net.minecraft.world.entity.HumanoidArm.LEFT
                ? center - 117 : center + 101;
        InventorySlotLocks.renderLockOverlay(ctx, x, ctx.guiHeight() - 19);
    }

    @Inject(method = "extractItemHotbar", at = @At("TAIL"))
    private void combatant$hotbarSlotLockOverlay(GuiGraphicsExtractor ctx, DeltaTracker delta, CallbackInfo ci) {
        if (minecraft.player == null || !InventorySlotLocks.hasLockedPlayerSlot()) return;
        int left = ctx.guiWidth() / 2 - 90 + 2;
        int y = ctx.guiHeight() - 19;
        for (int slot = 0; slot < 9; slot++) {
            if (InventorySlotLocks.isLocked(slot)) {
                InventorySlotLocks.renderLockOverlay(ctx, left + slot * 20, y);
            }
        }
    }

    @Inject(
            method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$customHotbar(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;

        CustomHotbar hotbar = CustomHotbar.get();
        CustomBar bar = CustomBar.get();
        if (hotbar == null && bar == null) return;

        boolean hotbarEnabled = hotbar != null && hotbar.isHudHotbarEnabled();
        boolean barEnabled = bar != null && bar.isHudBarEnabled() && bar.isHotbarXpBarEnabled();
        if (!hotbarEnabled && !barEnabled) return;
        if (!hotbarEnabled) return;

        CombatantRenderSystem.ensureFrameContext();
        boolean useJump = barEnabled && CustomBar.shouldUseJumpBar(mc);
        boolean useLocator = barEnabled && !useJump && CustomBar.shouldUseLocator(mc, bar);
        boolean drawXp = barEnabled && !useJump && !useLocator;

        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.HUD_MAIN)) {
            UiDeferredScheduler.withLayer(COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER, () -> {
                ViewportContext.beginUnscaled(ctx);
                CombatantRenderSystem.ui().drawContext().beginLayer();
                if (hotbarEnabled) {
                    CustomHotbar.renderBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                if (drawXp) {
                    CustomBar.renderXpBarBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                if (barEnabled && useJump) {
                    CustomBar.renderJumpBarBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                if (barEnabled && useLocator) {
                    CustomBar.renderLocatorBackground(CombatantRenderSystem.ui().drawContext(), mc);
                }
                CombatantRenderSystem.ui().drawContext().endLayer();
                ViewportContext.end(ctx);

                if (hotbarEnabled) {
                    CustomHotbar.renderItems(ctx, tickCounter, mc);
                }
            });
            combatant$appendVanillaHudReplacementMarker(ctx);

            if (drawXp) {
                CustomBar.renderXpBarText(ctx, mc);
            }
            if (hotbarEnabled) {
                ci.cancel();
            }
        }
    }

    @Inject(
            method = "extractItemHotbar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("TAIL")
    )
    private void combatant$customBarAfterVanillaHotbar(GuiGraphicsExtractor ctx, DeltaTracker tickCounter, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return;

        CustomHotbar hotbar = CustomHotbar.get();
        if (hotbar != null && hotbar.isHudHotbarEnabled()) return;

        CustomBar bar = CustomBar.get();
        if (bar == null || !bar.isHudBarEnabled() || !bar.isHotbarXpBarEnabled()) return;

        combatant$renderCustomBarOnly(ctx, tickCounter, mc, bar);
    }

    @Inject(
            method = "extractPortalOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$disableVanillaPortalOverlay(GuiGraphicsExtractor context, float nauseaStrength, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        ci.cancel();
    }

    @Inject(
            method = "extractSleepOverlay(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$disableVanillaSleepOverlay(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        if (RuntimeGate.isPanic()) return;
        ci.cancel();
    }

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

    @Inject(
            method = "extractHearts(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/entity/player/Player;IIIIFIIIZ)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$renderHealthBar(GuiGraphicsExtractor context,
                                           Player player,
                                           int x, int y, int lines,
                                           int regeneratingHeartIndex, float maxHealth,
                                           int lastHealth, int health,
                                           int absorption, boolean blinking,
                                           CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        if (!(player instanceof LocalPlayer clientPlayer)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;

        if (!SurvivalBars.active(mc, clientPlayer)) return;
        if (!SurvivalBars.replacesHealth(mc, clientPlayer)
                && !SurvivalBars.replacesArmor(mc, clientPlayer)) return;
        var healthPreview = SurvivalBars.replacesHealth(mc, clientPlayer)
                ? AppleSkinIntegration.healthPreview(clientPlayer)
                : AppleSkinIntegration.HealthPreview.NONE;

        CombatantRenderSystem.ensureFrameContext();
        try (RenderPhaseScope ignored = CombatantRenderSystem.phase(RenderPhase.HUD_MAIN)) {
            UiDeferredScheduler.withLayer(COMBATANT$VANILLA_HUD_REPLACEMENT_LAYER, () -> {
                ViewportContext.beginUnscaled(context);
                try {
                    var draw = CombatantRenderSystem.ui().drawContext();
                    draw.beginLayer();
                    try {
                        SurvivalBars.INSTANCE.render(draw, mc, clientPlayer, x, y, lines, maxHealth, absorption, healthPreview);
                    } finally {
                        draw.endLayer();
                    }
                } finally {
                    ViewportContext.end(context);
                }
            });
            combatant$appendVanillaHudReplacementMarker(context);
            if (SurvivalBars.replacesHealth(mc, clientPlayer)) ci.cancel();
        }
    }

    @Inject(method = "extractArmor(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/world/entity/player/Player;IIII)V",
            at = @At("HEAD"), cancellable = true)
    private static void combatant$replaceArmorRow(GuiGraphicsExtractor context, Player player,
                                                   int y, int rows, int rowSpacing, int x, CallbackInfo ci) {
        if (player instanceof LocalPlayer local && SurvivalBars.replacesArmor(Minecraft.getInstance(), local)) ci.cancel();
    }

    @Inject(method = "extractSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void combatant$colorizeHeldItemTooltip(GuiGraphicsExtractor context, CallbackInfo ci) {
        if (!RuntimeGate.canRunHud()) return;
        SwapTooltip swapTooltip = SwapTooltip.get();
        if (swapTooltip == null || !swapTooltip.isEnabled()) {
            return;
        }
        if (this.toolHighlightTimer <= 0 || this.lastToolHighlight == null || this.lastToolHighlight.isEmpty()) {
            SwapTooltip.clear();
            return;
        }

        MutableComponent name = Component.empty().append(this.lastToolHighlight.getHoverName());
        if (this.lastToolHighlight.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) {
            name.withStyle(net.minecraft.ChatFormatting.ITALIC);
        }

        int illegalColor = IllegalItemUtil.illegalColor();
        int topColor = TopEnchantUtil.topColor();
        int rarityColor = argbFrom(RarityColorUtil.INSTANCE.getRarityColor(this.lastToolHighlight));
        boolean hasIllegal = IllegalItemUtil.isIllegal(this.lastToolHighlight);
        boolean hasTop = !hasIllegal && TopEnchantUtil.hasTopEnchant(this.lastToolHighlight);
        int nameColor = hasIllegal ? illegalColor : (hasTop ? topColor : rarityColor);
        int alpha = (int) ((float) this.toolHighlightTimer * 256.0F / 10.0F);
        if (alpha > 255) alpha = 255;
        if (alpha <= 0) {
            SwapTooltip.clear();
            return;
        }
        float fade = alpha / 255f;
        int argb = 0xFF000000 | (nameColor & 0x00FFFFFF);
        SwapTooltip.capture(
                name.getString(),
                argb,
                fade,
                this.minecraft.gameMode.canHurtPlayer()
        );
        ci.cancel();
    }

    @Redirect(
            method = "extractPlayerHealth(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getAbsorptionAmount()F"
            )
    )
    private float combatant$ignoreAbsorptionForLayout(Player player) {
        if (!RuntimeGate.canRunHud()) {
            return player.getAbsorptionAmount();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && player instanceof LocalPlayer clientPlayer) {
            if (SurvivalBars.replacesHealth(mc, clientPlayer)) {
                return 0.0f;
            }
        }
        return player.getAbsorptionAmount();
    }

    @Redirect(
            method = "extractPlayerHealth(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getAttributeValue(Lnet/minecraft/core/Holder;)D"
            )
    )
    private double combatant$clampMaxHealthForLayout(Player player, Holder<Attribute> attribute) {
        if (!RuntimeGate.canRunHud()) {
            return player.getAttributes().getValue(attribute);
        }
        if (attribute == Attributes.MAX_HEALTH) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && player instanceof LocalPlayer clientPlayer) {
                if (SurvivalBars.replacesHealth(mc, clientPlayer)) {
                    return 20.0;
                }
            }
        }
        return player.getAttributes().getValue(attribute);
    }
}
