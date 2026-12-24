/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.render.helpers.SystemCursor;
import net.minecraft.util.Mth;

final class VisorChatScrollState {
    int scrollOffsetLines = 0;
    float smoothScrollOffsetLines = 0f;
    int maxScrollLines = 0;
    boolean draggingScrollbar = false;
    float sbTrackX, sbTrackY, sbTrackW, sbTrackH;
    float sbThumbY, sbThumbH;
    float sbDragOffset = 0f;
    long lastScrollInteractionMs = 0L;
    boolean sbEnabled = false;
    int sbTotalLines = 0;
    int sbVisibleLines = 0;
    float scrollHover;

    void resetScroll() {
        scrollOffsetLines = 0;
        smoothScrollOffsetLines = 0f;
        draggingScrollbar = false;
        sbEnabled = false;
        sbDragOffset = 0f;
    }
    void onNewMessage() {
        if (scrollOffsetLines > 0 && scrollOffsetLines <= 2) {
            scrollOffsetLines = 0;
            smoothScrollOffsetLines = 0f;
        }
    }
    void renderScrollbar(VisorChatPainter paint, VisorChatViewState VIEW,
            float boxX,
            float boxY,
            float boxW,
            float boxH,
            float startLine,
            int visibleLines,
            int totalLines,
            double mouseX,
            double mouseY) {
        if (visibleLines <= 0 || totalLines <= visibleLines) {
            sbEnabled = false;
            draggingScrollbar = false;
            return;
        }

        int scrollable = Math.max(1, totalLines - visibleLines);
        boolean hot;
        boolean recently = System.currentTimeMillis() - lastScrollInteractionMs < 850L;
        float trackW = 8.0f;
        float trackX = boxX;
        float trackY = boxY + 10f;
        float trackH = Math.max(1f, boxH - 20f);
        float thumbH = Math.min(trackH, Math.max(18f, trackH * ((float) visibleLines / totalLines)));
        float ratio = (float) startLine / (float) scrollable;
        float thumbY = trackY + (trackH - thumbH) * Math.clamp(ratio, 0f, 1f);

        sbTrackX = trackX;
        sbTrackY = trackY;
        sbTrackW = trackW;
        sbTrackH = trackH;
        sbThumbY = thumbY;
        sbThumbH = thumbH;
        sbEnabled = true;
        hot = draggingScrollbar || isScrollbarHovered(mouseX, mouseY);

        if (hot || draggingScrollbar) {
            SystemCursor.set(SystemCursor.CursorType.SCROLL);
        }

        scrollHover = VIEW.approach(scrollHover, hot ? 1f : recently ? 0.65f : 0.2f, 12f);
        int trackAlpha = Math.round(48f + 112f * scrollHover);
        int thumbAlpha = Math.round(110f + 145f * scrollHover);
        paint.drawScrollbar(trackX, trackY, trackW, trackH, thumbY, thumbH, trackAlpha, thumbAlpha);
    }
    boolean isScrollbarHovered(double mx, double my) {
        float hitPad = 8f;
        return sbEnabled &&
                mx >= sbTrackX - hitPad &&
                mx <= sbTrackX + sbTrackW + hitPad &&
                my >= sbTrackY - hitPad &&
                my <= sbTrackY + sbTrackH + hitPad;
    }
    void scrollToPosition(double my) {
        if (!sbEnabled || sbVisibleLines <= 0 || sbTotalLines <= sbVisibleLines) return;
        float trackSpan = sbTrackH - sbThumbH;
        if (trackSpan <= 0f) return;
        float rel = (float) (my - sbTrackY - sbDragOffset);
        float t = Math.clamp(rel / trackSpan, 0f, 1f);
        int scrollable = Math.max(0, sbTotalLines - sbVisibleLines);
        int targetStart = Math.round(t * scrollable);
        scrollOffsetLines = Math.clamp(sbTotalLines - sbVisibleLines - targetStart, 0, scrollable);
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    void close() {
        draggingScrollbar = false;
        sbEnabled = false;
        scrollOffsetLines = 0;
        smoothScrollOffsetLines = 0f;
    }

    void disable() {
        draggingScrollbar = false;
        sbEnabled = false;
    }

    void wheel(double delta) {
        int step = delta > 0 ? 3 : -3;
        scrollOffsetLines = Math.clamp(scrollOffsetLines + step, 0, maxScrollLines);
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    boolean onButton(double x, double y, boolean left, boolean pressed) {
        if (draggingScrollbar) {
            if (left && !pressed) draggingScrollbar = false;
            return true;
        }
        if (!left || !isScrollbarHovered(x, y)) return false;
        if (pressed) {
            draggingScrollbar = true;
            sbDragOffset = y >= sbThumbY && y <= sbThumbY + sbThumbH
                    ? (float) y - sbThumbY : sbThumbH * 0.5f;
            scrollToPosition(y);
        }
        return true;
    }

    boolean onMove(double y) {
        if (!draggingScrollbar) return false;
        scrollToPosition(y);
        return true;
    }
}
