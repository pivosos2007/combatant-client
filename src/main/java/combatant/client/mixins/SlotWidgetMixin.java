/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.features.module.modules.misc.NoInvLeak;
import combatant.client.features.module.modules.visuals.ItemHighlight;
import combatant.client.mixins.accessors.TooltipAccessor;
import combatant.client.util.player.inventory.InventorySlotLocks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
    @Unique
    private Slot combatant$slot() {
        return ((SlotWidget) (Object) this).slot();
    }

    @WrapOperation(
            method = "extractWidgetRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;item(Lnet/minecraft/world/item/ItemStack;III)V")
    )
    private void combatant$itemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int seed,
                                         Operation<Void> original) {
        combatant$drawItemHighlight(graphics, stack, x, y);
        original.call(graphics, stack, x, y, seed);
    }

    @WrapOperation(
            method = "extractWidgetRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fakeItem(Lnet/minecraft/world/item/ItemStack;III)V")
    )
    private void combatant$fakeItemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int seed,
                                             Operation<Void> original) {
        combatant$drawItemHighlight(graphics, stack, x, y);
        original.call(graphics, stack, x, y, seed);
    }

    @Unique
    private static void combatant$drawItemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        int color = ItemHighlight.color(stack, ItemHighlight.Surface.CONTAINERS);
        if (color != 0) graphics.fill(x, y, x + 16, y + 16, color);
    }

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void combatant$noInvLeakSlot(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Slot slot = combatant$slot();
        if (!NoInvLeak.hidesSlot(slot)) return;
        if (NoInvLeak.drawsPlaceholder()) {
            SlotWidget self = (SlotWidget) (Object) this;
            int x = self.getX() + 1;
            int y = self.getY() + 1;
            graphics.fill(GuiPipeline.DEFAULT, x, y, x + 16, y + 16, 0xFF3A3A3A);
        }
        ci.cancel();
    }

    @Inject(method = "extractWidgetRenderState", at = @At("TAIL"))
    private void combatant$lockedSlotOverlay(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Slot slot = combatant$slot();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !InventorySlotLocks.isLocked(slot, mc.player)) return;
        SlotWidget self = (SlotWidget) (Object) this;
        InventorySlotLocks.renderLockOverlay(graphics, self.getX() + 1, self.getY() + 1);
    }

    @WrapOperation(
            method = "updateTooltip",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/inventory/SlotWidget$TooltipProvider;forSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/client/gui/components/Tooltip;")
    )
    private Tooltip combatant$decorateSlotTooltip(SlotWidget.TooltipProvider provider, Slot slot,
                                                  Operation<Tooltip> original) {
        Tooltip tooltip = original.call(provider, slot);
        if (tooltip == null) return null;
        if (NoInvLeak.hidesTooltipOf(slot)) {
            return Tooltip.create(Component.literal(NoInvLeak.MASK));
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc == null ? null : mc.player;
        if (player == null) return tooltip;
        int index = InventorySlotLocks.playerSlotIndex(slot, player);
        if (index < 0) return tooltip;
        String reason = InventorySlotLocks.reason(index);
        if (reason == null) return tooltip;
        TooltipAccessor access = (TooltipAccessor) tooltip;
        List<Component> messages = new ArrayList<>(access.combatant$getMessages());
        messages.add(Component.translatable("combatant.inventory.locked_by", reason)
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        return TooltipAccessor.combatant$create(access.combatant$getTitle(), messages,
                access.combatant$getNarration(), access.combatant$getComponent(),
                access.combatant$getStyle(), access.combatant$isExtraSpaceAfterTitle(),
                access.combatant$isBesideCursor(), access.combatant$isSplitLines());
    }
}
