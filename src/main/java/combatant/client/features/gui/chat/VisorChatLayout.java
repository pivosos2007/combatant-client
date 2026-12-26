/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.chat.BetterChatMessageLayout.LayoutResult;
import combatant.client.features.gui.chat.BetterChatMessageLayout.VisualLine;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import java.util.Collections;
import java.util.List;
import net.minecraft.util.Mth;

final class VisorChatLayout {
    static final float PADDING = 5f;
    static final float LINE_SPACING = 2f;
    static final float MESSAGE_PAD_X = 7f;
    static final float MESSAGE_PAD_Y = 2f;
    static final float MESSAGE_GAP = 3f;
    static final float MESSAGE_INPUT_GAP = 6f;
    private static final float MESSAGE_TS_GAP = 6f;
    private static final int MAX_HISTORY = 32000;

    record History(List<ChatLine> messages, int totalMessages) {}
    record Frame(BetterChatFrameLayout geometry, float lineHeight, int visibleLimit) {}

    static History history(BetterChatStore store, BetterChat settings, boolean chatOpen, int visibleLimit, VisorChatScrollState scroll) {
        List<CommandOutput.MessageLine> commandOutputMessages = settings.hideVanilla()
                ? CommandOutput.recentMessages()
                : List.of();
        int totalMessages = store.size() + commandOutputMessages.size();
        List<ChatLine> messages;
        List<ChatLine> res = chatOpen ? BetterChatSearch.resultsFor(store) : null;
        if (res != null) {
            totalMessages = res.size();
            int tailBudget = Math.min(totalMessages, Math.max(visibleLimit + Math.max(scroll.scrollOffsetLines, (int) Math.ceil(scroll.smoothScrollOffsetLines)) + 20, visibleLimit + 10));
            int endIdx = totalMessages;
            int startIdx = Math.max(0, endIdx - tailBudget);
            if (startIdx > endIdx) startIdx = endIdx;
            messages = res.subList(startIdx, endIdx);
        } else {
            int tailBudget = chatOpen
                    ? Math.max(visibleLimit + Math.max(scroll.scrollOffsetLines, (int) Math.ceil(scroll.smoothScrollOffsetLines)) + 80, visibleLimit)
                    : Math.max(visibleLimit + 8, visibleLimit);
            int needed = Math.min(MAX_HISTORY, Math.min(totalMessages, tailBudget));
            messages = BetterChatRuntimeMessages.merge(
                    store.tail(Math.min(store.size(), needed)), commandOutputMessages, needed);
        }
        return new History(messages, totalMessages);
    }

    static Frame build(History history, BetterChat settings, VisorChatScrollState scroll, VisorChatViewState VIEW,
                       boolean autoFollow, boolean preview, boolean showTs, int visibleLimit,
                       float baseX, float baseY, float width, float stableHeight, float fontSize) {
        List<ChatLine> messages = history.messages();
        int totalMessages = history.totalMessages();
        int[] messageGroups = BetterChatMessageGrouping.groupIds(messages);
        boolean tsSeconds = settings.timestampSeconds();
        float tsWidth = 0f;
        if (showTs) {
            String sampleTs = tsSeconds ? "00:00:00" : "00:00";
            if (settings.timestampBrackets()) sampleTs = "[" + sampleTs + "]";
            tsWidth = BetterChatTextSupport.width(BetterChatTextSupport.interRegular(), sampleTs, Math.max(9f, fontSize * 0.72f)) + MESSAGE_TS_GAP;
        }
        float contentWidth = Math.max(32f, width - PADDING * 2f - MESSAGE_PAD_X * 2f - tsWidth - 10f);
        int lineTarget = visibleLimit + Math.max(scroll.scrollOffsetLines, (int) Math.ceil(scroll.smoothScrollOffsetLines)) + Math.max(10, visibleLimit / 2) + 2;
            LayoutResult layoutResult = BetterChatMessageLayout.tail(
                messages, messageGroups, fontSize, contentWidth, lineTarget);
            List<VisualLine> allLines = layoutResult.lines();
        float lineHeight = fontSize + LINE_SPACING;
        float boxHeight;
        List<VisualLine> visible;
        int localStart;
        float lineYOffset = 0f;
        int targetVisibleForBox = visibleLimit;
        if (allLines.isEmpty()) {
            scroll.maxScrollLines = 0;
            scroll.sbTotalLines = 0;
            scroll.sbVisibleLines = 0;
            boxHeight = 0f;
            visible = Collections.emptyList();
            scroll.smoothScrollOffsetLines = 0f;
        } else {
            int lineCount = allLines.size();
            int observedMessages = Math.max(1, layoutResult.messagesSeen());
            float avgLinesPerMsg = Math.max(1f, (float) lineCount / (float) observedMessages);
            int estimatedTotalLines = observedMessages >= totalMessages ? lineCount : Math.max(lineCount, (int) Math.ceil(avgLinesPerMsg * totalMessages));
            scroll.maxScrollLines = Math.max(0, estimatedTotalLines - visibleLimit);
            scroll.scrollOffsetLines = Math.clamp(scroll.scrollOffsetLines, 0, scroll.maxScrollLines);
            if (scroll.scrollOffsetLines == 0) scroll.unreadCount = 0;
            if (autoFollow) {
                scroll.smoothScrollOffsetLines = 0f;
            } else {
                scroll.smoothScrollOffsetLines = Math.clamp(scroll.smoothScrollOffsetLines, 0f, scroll.maxScrollLines);
                scroll.smoothScrollOffsetLines = VIEW.approach(scroll.smoothScrollOffsetLines, scroll.scrollOffsetLines,
                        scroll.draggingScrollbar ? 48f : 16f);
                scroll.smoothScrollOffsetLines = ScalarInterpolation.snapWithinIeee(
                        scroll.smoothScrollOffsetLines,
                        scroll.scrollOffsetLines,
                        scroll.draggingScrollbar ? 0.01f : 0.035f
                );
            }



            int targetVisible = visibleLimit;
            targetVisibleForBox = Math.max(1, Math.min(targetVisible, lineCount));

            float globalStartFloat = autoFollow
                    ? Math.max(0f, lineCount - targetVisible)
                    : Math.max(0f, lineCount - visibleLimit - scroll.smoothScrollOffsetLines);
            int globalStart = Math.max(0, (int) Math.floor(globalStartFloat) - (autoFollow ? 4 : 1));
            int viewportStart = autoFollow
                    ? Math.max(0, lineCount - targetVisibleForBox)
                    : Math.clamp((int) Math.floor(globalStartFloat), 0, Math.max(0, lineCount - 1));
            int viewportEnd = Math.min(lineCount, viewportStart + targetVisibleForBox);
            int groupsForBox = countMessageGroups(allLines.subList(viewportStart, viewportEnd), targetVisibleForBox);

            localStart = Math.max(0, Math.min(globalStart, Math.max(0, lineCount - 1)));
            int endLine = autoFollow ? lineCount : Math.min(lineCount, localStart + targetVisibleForBox + 3);


            visible = allLines.subList(localStart, endLine);
            scroll.sbTotalLines = estimatedTotalLines;
            scroll.sbVisibleLines = targetVisibleForBox;

            boxHeight = messageStackHeight(targetVisibleForBox, groupsForBox, lineHeight);
            if (autoFollow) {
                int actualGroups = countMessageGroups(visible, visible.size());
                float actualHeight = messageStackHeight(visible.size(), actualGroups, lineHeight);

                lineYOffset = boxHeight - actualHeight;
            } else {
                lineYOffset = (localStart - globalStartFloat) * lineHeight;
            }
        }
        float frameY = baseY + stableHeight - boxHeight;
        lineYOffset += VIEW.updateTail(allLines, autoFollow && !BetterChatSearch.hasQuery() && !preview,
                lineHeight, MESSAGE_GAP, Math.max(0f, boxHeight * 0.5f));
        BetterChatFrameLayout frame = BetterChatFrameLayout.build(
                visible, baseX, frameY, width, boxHeight, fontSize, lineHeight, lineYOffset,
                showTs ? tsWidth : 0f,
                PADDING, MESSAGE_PAD_X, MESSAGE_PAD_Y, MESSAGE_GAP, LINE_SPACING,
                message -> preview ? 0f : VIEW.offset(message, settings));
        return new Frame(frame, lineHeight, visibleLimit);
    }

    private static int countMessageGroups(List<VisualLine> lines, int maxLines) {
        if (lines == null || lines.isEmpty() || maxLines <= 0) return 0;
        int groups = 0;
        int lastMessage = Integer.MIN_VALUE;
        int limit = Math.min(lines.size(), maxLines);
        for (int i = 0; i < limit; i++) {
            int messageGroup = lines.get(i).messageGroup();
            if (messageGroup != lastMessage) {
                groups++;
                lastMessage = messageGroup;
            }
        }
        return groups;
    }

    private static float messageStackHeight(int lineCount, int groupCount, float lineHeight) {
        if (lineCount <= 0) return 0f;
        return lineCount * lineHeight
                - LINE_SPACING
                + Math.max(0, groupCount - 1) * MESSAGE_GAP
                + MESSAGE_PAD_Y * 2f;
    }

    static float computeWidth(int screenW, float ratio) {
        float clamped = Math.clamp(ratio, 0.2f, 1.2f);
        float w = screenW * clamped;
        return Math.clamp(w, 320f, Math.max(320f, screenW - 32f));
    }

    static float stableHeight(BetterChat settings, float fontSize) {
        return messageStackHeight(settings.maxLines(), settings.maxLines(), fontSize + LINE_SPACING);
    }
}
