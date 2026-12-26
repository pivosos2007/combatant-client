/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.gui.inventory.VanillaContainerMotion;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.movement.InventoryMove;
import combatant.client.util.player.inventory.InventorySlotLocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin implements VanillaContainerMotion.Host {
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
            method = "slotClicked(Lnet/minecraft/client/gui/components/inventory/SlotWidget;IILnet/minecraft/world/inventory/ContainerInput;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$lockedSlotClicked(SlotWidget slot, int slotId, int button,
                                            ContainerInput input, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && InventorySlotLocks.blocks(menu,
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

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void combatant$inventoryMove$deferClose(CallbackInfo ci) {
        InventoryMove module = Modules.get(InventoryMove.class);
        if (module == null || !module.isEnabled()) return;
        if (module.shouldCancelHandledScreenClose((AbstractContainerScreen<?>) (Object) this)) {
            ci.cancel();
        }
    }
}
