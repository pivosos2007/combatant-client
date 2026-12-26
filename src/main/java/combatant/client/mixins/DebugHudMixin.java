/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.mixins;

import combatant.client.features.gui.hud.nondraggable.impl.DebugHudReplacement;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenOverlay.class)
public abstract class DebugHudMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void combatant$beginDebugHudReplacementFrame(GuiGraphicsExtractor context, CallbackInfo ci) {
        DebugHudReplacement.beginExtractFrame();
    }
}
