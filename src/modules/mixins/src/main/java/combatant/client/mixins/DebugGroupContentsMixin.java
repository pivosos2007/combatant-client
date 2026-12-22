/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.mixins;

import combatant.client.features.gui.hud.nondraggable.impl.DebugHudReplacement;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debug.DebugColumn;
import net.minecraft.client.gui.components.debug.DebugGroupContents;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(DebugGroupContents.class)
public abstract class DebugGroupContentsMixin {
    @Inject(method = "extract", at = @At("HEAD"), cancellable = true)
    private void combatant$captureDebugHudLines(GuiGraphicsExtractor context, int y, Font font,
                                                DebugColumn.Side side, int screenWidth,
                                                CallbackInfoReturnable<Rect2i> cir) {
        DebugGroupContents contents = (DebugGroupContents) (Object) this;
        if (!contents.customRenderers().isEmpty()) return;

        Component title = contents.group().title();
        List<String> lines = new ArrayList<>();
        if (title != null && !title.getString().isEmpty()) lines.add(title.getString());
        for (var fact : contents.facts()) {
            String name = fact.getFirst();
            Component value = fact.getSecond();
            String text = value == null ? "" : value.getString();
            lines.add(name == null || name.isEmpty() ? text : name + ": " + text);
        }
        lines.addAll(contents.lines());
        DebugHudReplacement.captureLines(lines, side == DebugColumn.Side.LEFT);

        int height = (contents.lines().size() + contents.facts().size()) * 9;
        if (title != null && font.width(title) > 0) height += 9;
        if (!contents.facts().isEmpty() && !contents.lines().isEmpty()) height += 2;
        cir.setReturnValue(new Rect2i(0, y, 0, height));
    }
}
