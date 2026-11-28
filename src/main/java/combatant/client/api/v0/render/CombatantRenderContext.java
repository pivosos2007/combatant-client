/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.api.v0.render;

import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.features.module.HudPhase;
import combatant.client.features.module.WorldPhase;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Carries stage-specific renderers and frame context to an addon rendering callback. */
public record CombatantRenderContext(
        String addonId,
        String callbackId,
        CombatantRenderStage stage,
        HudPhase hudPhase,
        WorldPhase worldPhase,
        UiDrawContext renderer2D,
        Renderer3D renderer3D,
        Renderer3D depthRenderer3D,
        TextRenderer textRenderer,
        GuiGraphicsExtractor guiContext,
        PoseStack poseStack,
        float tickDelta
) {
    public Minecraft client() {
        return Minecraft.getInstance();
    }
}
