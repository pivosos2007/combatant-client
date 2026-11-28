/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import combatant.client.features.gui.inventory.VanillaContainerSlide;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class VanillaContainerMouseMotionMixin {
    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
    private boolean combatant$containerClick(Screen screen, MouseButtonEvent event, boolean doubleClick,
                                             Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event), doubleClick);
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"))
    private boolean combatant$containerRelease(Screen screen, MouseButtonEvent event, Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event));
    }

    @WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
    private boolean combatant$containerScroll(Screen screen, double x, double y, double dx, double dy,
                                              Operation<Boolean> original) {
        return original.call(screen, x, VanillaContainerMotion.localY(screen, y), dx, dy);
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseMoved(DD)V"))
    private void combatant$containerMouseMoved(Screen screen, double x, double y, Operation<Void> original) {
        original.call(screen, x, VanillaContainerMotion.localY(screen, y));
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/screens/Screen;mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"))
    private boolean combatant$containerDrag(Screen screen, MouseButtonEvent event, double dx, double dy,
                                            Operation<Boolean> original) {
        return original.call(screen, VanillaContainerSlide.localEvent(screen, event), dx, dy);
    }

}
