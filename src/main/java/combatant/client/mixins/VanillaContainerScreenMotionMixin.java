/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import combatant.client.features.gui.inventory.VanillaContainerSlide;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Screen.class)
public abstract class VanillaContainerScreenMotionMixin {
    @WrapOperation(method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void combatant$containerBackground(Screen screen, GuiGraphicsExtractor graphics, int mouseX,
                                               int mouseY, float delta, Operation<Void> original) {
        int offset = 0;
        if (screen instanceof VanillaContainerMotion.Host host) {
            var motion = host.combatant$containerMotion();
            if (!motion.isSettled()) offset = motion.beginFrame(Util.getMillis(), VanillaContainerSlide.canAnimate(screen));
        }
        if (offset == 0) {
            original.call(screen, graphics, mouseX, mouseY, delta);
            return;
        }
        int frameOffset = offset;
        combatant$translateContainer(graphics, offset,
                () -> original.call(screen, graphics, mouseX, mouseY - frameOffset, delta));
    }

    @WrapOperation(method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void combatant$containerContents(Screen screen, GuiGraphicsExtractor graphics, int mouseX,
                                             int mouseY, float delta, Operation<Void> original) {
        int offset = VanillaContainerMotion.displayedOffset(screen);
        if (offset == 0) {
            original.call(screen, graphics, mouseX, mouseY, delta);
            return;
        }
        combatant$translateContainer(graphics, offset,
                () -> original.call(screen, graphics, mouseX, mouseY - offset, delta));
    }

    @WrapMethod(method = "extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V")
    private void combatant$stationaryScreenBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                                      float delta, Operation<Void> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        if (offset == 0) {
            original.call(graphics, mouseX, mouseY, delta);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(0f, -offset);
            VanillaContainerMotion.withExtractionOffset(0,
                    () -> original.call(graphics, mouseX, mouseY + offset, delta));
        } finally {
            pose.popMatrix();
        }
    }

    @Unique
    private static void combatant$translateContainer(GuiGraphicsExtractor graphics, int offset, Runnable task) {
        var pose = graphics.pose();
        pose.pushMatrix();
        try {
            pose.translate(0f, offset);
            VanillaContainerMotion.withExtractionOffset(offset, task);
        } finally {
            pose.popMatrix();
        }
    }

}
