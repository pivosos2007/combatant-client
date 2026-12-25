/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.features.gui.hud.nondraggable.impl.BetterButtons;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SpriteIconButton.class)
public abstract class SpriteIconButtonMixin {

    @Shadow
    protected SpriteIconButton.DisplayState displayState;

    @Inject(
            method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$drawIcon(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        BetterButtons buttons = BetterButtons.get();
        if (buttons == null || !buttons.useUiButtons()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && ClientScreen.current() instanceof MerchantScreen) return;
        SpriteIconButton self = (SpriteIconButton) (Object) this;
        AbstractWidget widget = self;

        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        boolean hovered = widget.isMouseOver(mouseX, mouseY);
        float hover = BetterButtons.updateHover(widget, hovered, mouseX, mouseY);
        if (displayState == SpriteIconButton.DisplayState.TEXT_ONLY) {
            BetterButtons.enqueueButton(widget, widget.getMessage(), hover, widget.isActive(), widget.isFocused());
        } else {
            boolean iconOnly = displayState == SpriteIconButton.DisplayState.ICON_ONLY;
            BetterButtons.enqueueTextIconButton(self, iconOnly, hover, widget.isActive(), widget.isFocused());
        }
        ci.cancel();
    }
}
