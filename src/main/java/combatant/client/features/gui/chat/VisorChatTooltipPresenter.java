/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.chat.ChatHoverUtil.HoverTip;
import combatant.client.features.gui.hud.nondraggable.impl.BetterTooltips;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import static combatant.client.features.theme.Theme.theme;

final class VisorChatTooltipPresenter {
    private boolean tooltipCaptured;
    private static final float CHAT_TOOLTIP_OFFSET_X = 6f;
    private static final float CHAT_TOOLTIP_OFFSET_Y = 12f;

    void captureTooltip(HoverTip tip, double rawX, double rawY, GuiGraphicsExtractor ctx) {
        if (tip == null || ctx == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        float guiScale = Math.max(1.0f, (float) mc.getWindow().getGuiScale());
        int mx = Math.round((float) (rawX / guiScale) + CHAT_TOOLTIP_OFFSET_X);
        int my = Math.round((float) (rawY / guiScale) + CHAT_TOOLTIP_OFFSET_Y);
        List<FormattedCharSequence> lines = buildOrderedTooltipLines(tip);
        if (lines.isEmpty()) return;

        if (tip.item() != null && !tip.item().isEmpty()) {
            BetterTooltips.captureItemTooltipOrdered(lines, DefaultTooltipPositioner.INSTANCE, mx, my, tip.item(), ctx);
        } else {
            BetterTooltips.captureTooltipOrdered(lines, DefaultTooltipPositioner.INSTANCE, mx, my);
        }
        BetterTooltips.useFlatPresentation();
        tooltipCaptured = true;
    }
    void renderCapturedTooltip(GuiGraphicsExtractor ctx) {
        if (!tooltipCaptured) return;
        BetterTooltips.renderTooltipWithContext(ctx);
        tooltipCaptured = false;
    }
    List<FormattedCharSequence> buildOrderedTooltipLines(HoverTip tip) {
        if (tip == null || tip.lines() == null || tip.lines().isEmpty()) return Collections.emptyList();
        List<FormattedCharSequence> out = new ArrayList<>(tip.lines().size());
        for (ChatHoverUtil.ColoredLine line : tip.lines()) {
            int argb = line.color() != 0 ? line.color() : theme().textPrimary();
            int rgb = argb & 0x00FFFFFF;
            Component text = Component.literal(line.text()).setStyle(Style.EMPTY.withColor(net.minecraft.network.chat.TextColor.fromRgb(rgb)));
            out.add(text.getVisualOrderText());
        }
        return out;
    }

    void begin(GuiGraphicsExtractor ctx) {
        tooltipCaptured = false;
        if (ctx != null) {
            BetterTooltips.beginTooltipFrame();
            BetterTooltips.setDrawContext(ctx);
        }
    }

    void reset() { tooltipCaptured = false; }
}
