/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.math.HudScale;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

import static combatant.client.features.gui.chat.VisorChatSupport.mulAlpha;
import static combatant.client.features.gui.chat.VisorChatSupport.staggeredAppear;
import static combatant.client.features.gui.chat.VisorChatSupport.withAlpha;
import static combatant.client.features.theme.Theme.theme;

final class VisorChatContextMenu {
    private boolean open;
    private float x, y;
    private List<MenuEntry> entries = List.of();
    private float contextMenuAppearProgress;
    private float lastFontSizeForUi = 16f;
    private static final float MENU_PAD_X = 8f;
    private static final float MENU_PAD_Y = 7f;

    boolean isOpen() { return open; }

    void close() {
        open = false;
        entries = List.of();
        contextMenuAppearProgress = 0f;
    }

    void show(double mx, double my, List<MenuEntry> items, float fontSize) {
        if (items.isEmpty()) { close(); return; }
        entries = List.copyOf(items);
        lastFontSizeForUi = fontSize;
        contextMenuAppearProgress = 0f;
        float fs = Math.max(12f, fontSize * 0.92f);
        Minecraft mc = Minecraft.getInstance();
        float sw = HudScale.virtualWidth(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        float sh = HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        x = Math.clamp((float) mx, 4f, Math.max(4f, sw - width(fs) - 4f));
        y = Math.clamp((float) my, 4f, Math.max(4f, sh - height(fs) - 10f));
        open = true;
    }

    boolean onButton(double mx, double my, boolean left, boolean pressed) {
        if (!open || !left) return false;
        MenuEntry entry = pressed && contains(mx, my) ? pick(my) : null;
        close();
        if (entry != null) entry.action().run();
        return true;
    }

    private static float itemHeight(float fontSize) {
        return Math.max(20f, fontSize + 7f);
    }

    boolean contains(double mx, double my) {
        if (!open) return false;
        float fontSize = Math.max(12f, lastFontSizeForUi * 0.92f);
        float menuEase = Easing.IN_OUT_CUBIC.applyClampedIeee(contextMenuAppearProgress);
        float panelY = y + (1f - menuEase) * 6f;
        return mx >= x && mx <= x + width(fontSize)
                && my >= panelY && my <= panelY + height(fontSize);
    }

    MenuEntry pick(double my) {
        if (!open) return null;
        float fontSize = Math.max(12f, lastFontSizeForUi * 0.92f);
        float itemH = itemHeight(fontSize);
        float menuEase = Easing.IN_OUT_CUBIC.applyClampedIeee(contextMenuAppearProgress);
        float panelOffsetY = (1f - menuEase) * 6f;
        float cy = y + MENU_PAD_Y;
        for (int i = 0; i < entries.size(); i++) {
            float rowEase = staggeredAppear(contextMenuAppearProgress, i, entries.size());
            float top = cy + i * itemH + panelOffsetY + (1f - rowEase) * 3.5f;
            float bottom = top + itemH;
            if (rowEase > 0.90f && my >= top && my <= bottom) {
                return entries.get(i);
            }
        }
        return null;
    }

    void render(VisorChatPainter paint, float mouseX, float mouseY, float fontSize) {
        if (!open || entries.isEmpty()) return;
        lastFontSizeForUi = fontSize;

        contextMenuAppearProgress = ScalarInterpolation.stepByRateIeee(
                contextMenuAppearProgress,
                1f,
                FastFps.frameTiming().frameDeltaSeconds(),
                12.0f
        );
        contextMenuAppearProgress = ScalarInterpolation.snapWithinIeee(contextMenuAppearProgress, 1f, 0.015f);
        float menuEase = Easing.IN_OUT_CUBIC.applyClampedIeee(contextMenuAppearProgress);

        float fs = Math.max(12f, fontSize * 0.92f);
        float itemH = itemHeight(fs);
        float w = width(fs);
        float h = height(fs);
        float panelOffsetY = (1f - menuEase) * 6f;
        float panelY = y + panelOffsetY;

        paint.drawPanel(x, panelY, w, h, 0.94f * menuEase, true);

        try (var clip = VisorChatProjection.clip(x, panelY, w, h)) {
        float accentX = x + 5f;
        paint.drawRect(accentX, panelY + MENU_PAD_Y + 2f, 2f, h - MENU_PAD_Y * 2f - 4f, mulAlpha(withAlpha(theme().accent(), 0x72), menuEase));

        float cy = y + MENU_PAD_Y;
        for (int i = 0; i < entries.size(); i++) {
            MenuEntry entry = entries.get(i);
            float rowEase = staggeredAppear(contextMenuAppearProgress, i, entries.size());
            float finalTop = cy + i * itemH;
            float top = finalTop + panelOffsetY + (1f - rowEase) * 3.5f;
            boolean hover = rowEase > 0.90f
                    && mouseX >= x && mouseX <= x + w
                    && mouseY >= top && mouseY <= top + itemH;
            if (hover) {
                paint.drawRect(x + 8f, top + 1f, w - 16f, itemH - 2f, mulAlpha(withAlpha(theme().surfaceHover(), 0xAA), rowEase));
                paint.drawOutline(x + 8f, top + 1f, w - 16f, itemH - 2f, 0.55f, mulAlpha(withAlpha(theme().accent(), 0x66), rowEase), mulAlpha(withAlpha(theme().accentSoft(), 0x38), rowEase));
            }

            float dot = 3.2f;
            int dotColor = hover ? withAlpha(theme().accent(), 0xE0) : withAlpha(theme().textMuted(), 0x70);
            paint.drawRect(x + 14f + (1f - rowEase) * 4f, top + (itemH - dot) * 0.5f, dot, dot, mulAlpha(dotColor, rowEase * menuEase));

            float textY = top + (itemH - BetterChatTextSupport.height(BetterChatTextSupport.montserratMedium(), fs)) * 0.5f;
            int textColor = hover ? theme().textPrimary() : withAlpha(theme().textPrimary(), 0xE4);
            paint.drawText(
                    BetterChatTextSupport.montserratMedium(),
                    entry.label(),
                    x + 24f + (1f - rowEase) * 5f,
                    textY,
                    fs,
                    mulAlpha(textColor, rowEase * menuEase),
                    true
            );
        }
        }
    }

    private float width(float fontSize) {
        float maxText = 0f;
        for (MenuEntry e : entries) {
            maxText = Math.max(maxText, BetterChatTextSupport.width(BetterChatTextSupport.montserratMedium(), e.label(), fontSize));
        }
        return Math.max(168f, maxText + MENU_PAD_X * 2f + 34f);
    }

    private float height(float fontSize) {
        return MENU_PAD_Y * 2f + entries.size() * itemHeight(fontSize);
    }

    record MenuEntry(String label, Runnable action) {
    }
}
