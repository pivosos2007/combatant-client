/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.SystemCursor;
import net.minecraft.client.resources.language.I18n;

import static combatant.client.features.theme.Theme.theme;

final class VisorChatScrollState {
    int scrollOffsetLines = 0;
    float smoothScrollOffsetLines = 0f;
    int maxScrollLines = 0;
    int unreadCount = 0;
    boolean draggingScrollbar = false;
    float sbTrackX, sbTrackY, sbTrackW, sbTrackH;
    float sbThumbY, sbThumbH;
    float sbDragOffset = 0f;
    long lastScrollInteractionMs = 0L;
    boolean sbEnabled = false;
    int sbTotalLines = 0;
    int sbVisibleLines = 0;
    float scrollHover;
    float jumpX, jumpY, jumpW, jumpH;
    boolean jumpVisible = false;
    float jumpHover = 0f;

    void resetScroll() {
        scrollOffsetLines = 0;
        smoothScrollOffsetLines = 0f;
        unreadCount = 0;
        draggingScrollbar = false;
        sbEnabled = false;
        jumpVisible = false;
        sbDragOffset = 0f;
    }

    void scrollToBottom() {
        scrollOffsetLines = 0;
        unreadCount = 0;
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    void scrollToTop() {
        scrollOffsetLines = Math.max(0, maxScrollLines);
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    void scrollPage(int direction) {
        int page = Math.max(1, sbVisibleLines - 1);
        scrollOffsetLines = Math.clamp(scrollOffsetLines + (direction > 0 ? page : -page), 0, maxScrollLines);
        if (scrollOffsetLines == 0) unreadCount = 0;
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    void onNewMessage() {
        if (scrollOffsetLines > 0 && scrollOffsetLines <= 2) {
            scrollOffsetLines = 0;
            smoothScrollOffsetLines = 0f;
            unreadCount = 0;
        } else if (scrollOffsetLines > 2) {
            unreadCount++;
        }
    }

    private static String tr(String key, String fallback, Object... args) {
        String value = args.length == 0 ? I18n.get(key) : I18n.get(key, args);
        return value == null || value.equals(key) ? (args.length == 0 ? fallback : String.format(fallback, args)) : value;
    }

    void renderJumpToBottom(VisorChatPainter paint, VisorChatViewState view,
                            float boxX, float boxY, float boxW, float boxH,
                            float fontSize, double mouseX, double mouseY) {
        if (scrollOffsetLines <= 0) {
            jumpVisible = false;
            jumpHover = view.approach(jumpHover, 0f, 15f);
            return;
        }
        String label = unreadCount > 0
                ? tr("better_chat.jump_to_bottom_unread", "\u2193 %d new", unreadCount)
                : tr("better_chat.jump_to_bottom", "\u2193 Latest");
        TextRenderer tr = BetterChatTextSupport.interRegular();
        float chipFont = Math.max(9.5f, fontSize * 0.72f);
        float textW = BetterChatTextSupport.width(tr, label, chipFont);
        float textH = BetterChatTextSupport.height(tr, chipFont);
        float padX = 8f;
        float chipW = textW + padX * 2f;
        float chipH = Math.max(18f, textH + 7f);
        float chipX = boxX + boxW - chipW - 8f;
        float chipY = boxY + boxH - chipH - 6f;

        jumpX = chipX;
        jumpY = chipY;
        jumpW = chipW;
        jumpH = chipH;
        jumpVisible = true;

        boolean hot = isJumpButtonHovered(mouseX, mouseY);
        if (hot) SystemCursor.set(SystemCursor.CursorType.HAND);
        jumpHover = view.approach(jumpHover, hot ? 1f : 0f, 14f);

        paint.drawBlur(chipX, chipY, chipW, chipH, 0.85f);
        paint.drawRect(chipX, chipY, chipW, chipH,
                VisorChatPainter.alpha(0x101820, 0.76f + 0.14f * jumpHover));
        paint.drawRect(chipX, chipY, chipW, 1f,
                VisorChatPainter.alpha(theme().accent(), unreadCount > 0 ? 0.95f : 0.65f + 0.30f * jumpHover));
        paint.drawRect(chipX, chipY + chipH - 1f, chipW, 1f,
                VisorChatPainter.alpha(theme().accent(), 0.25f + 0.45f * jumpHover));
        paint.drawText(tr, label, chipX + padX, chipY + (chipH - textH) * 0.5f,
                chipFont, unreadCount > 0 ? theme().textPrimary() : VisorChatSupport.mulAlpha(theme().textPrimary(), 0.88f + 0.12f * jumpHover), false);
    }

    boolean isJumpButtonHovered(double mx, double my) {
        return jumpVisible && mx >= jumpX && mx <= jumpX + jumpW && my >= jumpY && my <= jumpY + jumpH;
    }

    boolean onJumpButton(double mx, double my, boolean left, boolean pressed) {
        if (!left || !isJumpButtonHovered(mx, my)) return false;
        if (pressed) scrollToBottom();
        return true;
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
        if (scrollOffsetLines == 0) unreadCount = 0;
        lastScrollInteractionMs = System.currentTimeMillis();
    }

    void close() {
        draggingScrollbar = false;
        sbEnabled = false;
        jumpVisible = false;
        scrollOffsetLines = 0;
        smoothScrollOffsetLines = 0f;
        unreadCount = 0;
    }

    void disable() {
        draggingScrollbar = false;
        sbEnabled = false;
        jumpVisible = false;
    }

    void wheel(double delta) {
        int step = delta > 0 ? 3 : -3;
        scrollOffsetLines = Math.clamp(scrollOffsetLines + step, 0, maxScrollLines);
        if (scrollOffsetLines == 0) unreadCount = 0;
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
