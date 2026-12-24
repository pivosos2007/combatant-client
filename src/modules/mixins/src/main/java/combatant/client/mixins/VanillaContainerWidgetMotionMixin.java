/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(WidgetTooltipHolder.class)
public abstract class VanillaContainerWidgetMotionMixin {
    @WrapMethod(method = "createTooltipPositioner(Lnet/minecraft/client/gui/navigation/ScreenRectangle;ZZZ)Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;")
    private ClientTooltipPositioner combatant$containerWidgetTooltip(ScreenRectangle rectangle, boolean hovered,
                                                                     boolean focused, boolean besideCursor,
                                                                     Operation<ClientTooltipPositioner> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        if (offset != 0) {
            rectangle = new ScreenRectangle(rectangle.left(), rectangle.top() + offset, rectangle.width(), rectangle.height());
        }
        return original.call(rectangle, hovered, focused, besideCursor);
    }
}
