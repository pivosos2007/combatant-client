/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.features.module.modules.visuals.ItemHighlight;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import combatant.client.util.player.inventory.InventorySlotLocks;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.ArrayList;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.NoInvLeak;
import net.minecraft.client.renderer.RenderPipelines;
import combatant.client.features.module.modules.movement.InventoryMove;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin implements VanillaContainerMotion.Host {
    @Shadow protected Slot hoveredSlot;
    @Shadow @Final protected AbstractContainerMenu menu;
    @Unique private final VanillaContainerMotion combatant$containerMotion = new VanillaContainerMotion();

    @Override
    public VanillaContainerMotion combatant$containerMotion() {
        return combatant$containerMotion;
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void combatant$containerLayoutChanged(CallbackInfo ci) {
        combatant$containerMotion.layoutChanged();
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void combatant$containerAnimationRemoved(CallbackInfo ci) {
        combatant$containerMotion.reset();
    }


    @Inject(
            method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$lockedSlotClicked(Slot slot, int slotId, int button,
                                            ContainerInput input, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && InventorySlotLocks.blocks(menu, slot,
                slotId, button, input, mc.player, null)) ci.cancel();
    }

    @Inject(method = "checkHotbarKeyPressed", at = @At("HEAD"), cancellable = true)
    private void combatant$guardInventoryOffhandKey(KeyEvent key, CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && InventorySlotLocks.isLocked(InventorySlotLocks.OFFHAND)
                && mc.options.keySwapOffhand.matches(key)) {
            cir.setReturnValue(true);
        }
    }

    @WrapOperation(method = "extractSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;item(Lnet/minecraft/world/item/ItemStack;III)V"))
    private void combatant$itemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int seed,
                                        Operation<Void> original) {
        combatant$drawItemHighlight(graphics, stack, x, y);
        original.call(graphics, stack, x, y, seed);
    }

    @WrapOperation(method = "extractSlot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fakeItem(Lnet/minecraft/world/item/ItemStack;III)V"))
    private void combatant$fakeItemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int seed,
                                            Operation<Void> original) {
        combatant$drawItemHighlight(graphics, stack, x, y);
        original.call(graphics, stack, x, y, seed);
    }

    private static void combatant$drawItemHighlight(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y) {
        int color = ItemHighlight.color(stack, ItemHighlight.Surface.CONTAINERS);
        if (color != 0) graphics.fill(x, y, x + 16, y + 16, color);
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void combatant$lockedSlotOverlay(GuiGraphicsExtractor graphics, Slot slot,
                                            int mouseX, int mouseY, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !InventorySlotLocks.isLocked(slot, mc.player)) return;
        InventorySlotLocks.renderLockOverlay(graphics, slot.x, slot.y);
    }

    @Inject(method = "getTooltipFromContainerItem", at = @At("RETURN"), cancellable = true)
    private void combatant$lockedItemTooltip(ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int index = InventorySlotLocks.playerSlotIndex(hoveredSlot, mc.player);
        if (index < 0) return;
        String reason = InventorySlotLocks.reason(index);
        if (reason == null || cir.getReturnValue() == null) return;
        List<Component> result = new ArrayList<>(cir.getReturnValue());
        result.add(Component.translatable("combatant.inventory.locked_by", reason)
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        cir.setReturnValue(result);
    }

    @Inject(method = "extractSlot", at = @At("HEAD"), cancellable = true)
    private void combatant$noInvLeakSlot(GuiGraphicsExtractor graphics, Slot slot,
                                         int mouseX, int mouseY, CallbackInfo ci) {
        if (!NoInvLeak.hidesSlot(slot)) return;
        if (NoInvLeak.drawsPlaceholder()) {
            graphics.fill(RenderPipelines.GUI, slot.x, slot.y, slot.x + 16, slot.y + 16, 0xFF3A3A3A);
        }
        ci.cancel();
    }

    @Inject(method = "getTooltipFromContainerItem", at = @At("RETURN"), cancellable = true)
    private void combatant$noInvLeakTooltip(ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        if (NoInvLeak.hidesTooltipOf(hoveredSlot)) {
            cir.setReturnValue(List.of(Component.literal(NoInvLeak.MASK)));
        }
    }


    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void combatant$inventoryMove$deferClose(CallbackInfo ci) {
        InventoryMove module = Modules.get(InventoryMove.class);
        if (module == null || !module.isEnabled()) return;
        if (module.shouldCancelHandledScreenClose((AbstractContainerScreen<?>) (Object) this)) {
            ci.cancel();
        }
    }
}
