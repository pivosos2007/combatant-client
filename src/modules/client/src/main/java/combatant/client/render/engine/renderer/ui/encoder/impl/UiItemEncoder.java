/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.ItemBatch;
import combatant.client.render.engine.renderer.ui.ItemDrawCommand;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class UiItemEncoder {
    private UiItemEncoder() {}

    public static void encode(UiDrawContext context, UiItemComponent component) {
        GuiGraphicsExtractor graphics = ViewportContext.getCurrentContext();
        context.record(UiCommandKind.ITEM);
        if (!context.batches().isActive()) return;
        ItemDrawCommand command = new ItemDrawCommand(
                graphics,
                component.player(),
                component.stack(),
                (float) component.x(),
                (float) component.y(),
                component.scaleX(),
                component.scaleY(),
                component.pivotX(),
                component.pivotY(),
                component.pivoted(),
                component.seed(),
                component.drawItem(),
                component.overlayFlags(),
                component.countText(),
                component.durabilityThreshold(),
                component.durabilityColorThreshold(),
                (float) (context.effectiveOpacity())
        );
        ItemBatch batch = context.batches().getOrCreateItemBatch(graphics);
        if (batch != null) batch.add(command);
    }
}
