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
import net.minecraft.client.gui.components.ScaledWidgetSprites;
import net.minecraft.client.gui.components.SpriteIconCycleButton;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Function;

@Mixin(SpriteIconCycleButton.class)
public abstract class SpriteIconCycleButtonMixin<Value> {

    @Shadow
    @Final
    private Function<Value, ScaledWidgetSprites> valueSprite;

    @Inject(method = "extractContents(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
            at = @At("HEAD"), cancellable = true)
    private void combatant$drawIcon(GuiGraphicsExtractor ctx, CallbackInfo ci) {
        BetterButtons buttons = BetterButtons.get();
        int mouseX = ctx.mouseX();
        int mouseY = ctx.mouseY();
        if (buttons == null || !buttons.useUiButtons()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && ClientScreen.current() instanceof MerchantScreen) return;
        SpriteIconCycleButton<Value> self = (SpriteIconCycleButton<Value>) (Object) this;
        AbstractWidget widget = self;

        boolean hovered = widget.isMouseOver(mouseX, mouseY);
        float hover = BetterButtons.updateHover(widget, hovered, mouseX, mouseY);

        ScaledWidgetSprites sprites = valueSprite.apply(self.getValue());
        Identifier icon = sprites != null
                ? sprites.sprites().get(widget.isActive(), widget.isHighlighted())
                : null;
        BetterButtons.enqueueCyclingButton(self, icon, false, hover, widget.isActive(), widget.isFocused());
        ci.cancel();
    }
}
