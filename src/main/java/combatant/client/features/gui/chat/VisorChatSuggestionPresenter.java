/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.command.CommandManager;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.mixins.accessors.ChatScreenAccessor;
import combatant.client.mixins.accessors.SuggestionWindowAccessor;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.chat.ChatPasswordHeuristics;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.screen.ClientScreen;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.util.Mth;

import static combatant.client.features.gui.chat.VisorChatSupport.fitText;
import static combatant.client.features.gui.chat.VisorChatSupport.mulAlpha;
import static combatant.client.features.gui.chat.VisorChatSupport.selectionEnd;
import static combatant.client.features.gui.chat.VisorChatSupport.selectionStart;
import static combatant.client.features.gui.chat.VisorChatSupport.setCursorSafe;
import static combatant.client.features.gui.chat.VisorChatSupport.staggeredAppear;
import static combatant.client.features.theme.Theme.theme;

final class VisorChatSuggestionPresenter {
    boolean suggestActive = false;
    float suggestX, suggestY, suggestW, suggestH, suggestItemH;
    float suggestRowsX, suggestRowsY, suggestRowsW, suggestRowsH;
    int suggestStart, suggestVisible, suggestTotal;
    net.minecraft.client.gui.components.CommandSuggestions.SuggestionsList suggestWindow;
    List<com.mojang.brigadier.suggestion.Suggestion> suggestEntries = Collections.emptyList();
    boolean lastHoverWasOutsideSuggest = true;
    boolean suggestHasScrollbar = false;
    boolean suggestDraggingScrollbar = false;
    float suggestTrackX, suggestTrackY, suggestTrackW, suggestTrackH, suggestThumbH;
    int suggestCurrentStart = -1;
    int suggestCurrentSelection = -1;
    float suggestAppearProgress = 0f;
    String lastSuggestInput = "";
    int lastSuggestCursor = -1;
    int lastSuggestSelStart = -1;
    int lastSuggestSelEnd = -1;
    CommandSuggestorBridge.SuggestionSnapshot lastSnapshot = null;
    int lastSuggestionHash = 0;
    ChatScreen storedScreen;

    boolean isInsideSuggestRows(double mx, double my) {
        if (!suggestActive) return false;
        return mx >= suggestRowsX && mx <= suggestRowsX + suggestRowsW
                && my >= suggestRowsY && my <= suggestRowsY + suggestRowsH;
    }
    boolean isInsideSuggestWindow(double mx, double my) {
        if (!suggestActive) return false;
        return mx >= suggestX && mx <= suggestX + suggestW && my >= suggestY && my <= suggestY + suggestH;
    }
    boolean isInsideSuggestScrollbar(double mx, double my) {
        if (!suggestActive || !suggestHasScrollbar) return false;
        float hitPad = 4f;
        return mx >= suggestTrackX - hitPad &&
                mx <= suggestTrackX + suggestTrackW + hitPad &&
                my >= suggestTrackY - hitPad &&
                my <= suggestTrackY + suggestTrackH + hitPad;
    }
    void scrollSuggestToPosition(double my) {
        if (!suggestHasScrollbar || suggestVisible <= 0 || suggestTotal <= suggestVisible) return;
        float trackSpan = suggestTrackH - suggestThumbH;
        if (trackSpan <= 0f) return;
        float rel = (float) (my - suggestTrackY - suggestThumbH * 0.5f);
        float t = Math.clamp(rel / trackSpan, 0f, 1f);
        int scrollable = Math.max(0, suggestTotal - suggestVisible);
        int targetStart = Math.round(t * scrollable);
        suggestCurrentStart = Math.clamp(targetStart, 0, scrollable);
        applySuggestionWindowState(suggestCurrentStart, suggestCurrentSelection);
    }
    void applySuggestionWindowState(int start, int selection) {
        if (suggestWindow == null) return;
        SuggestionWindowAccessor acc = (SuggestionWindowAccessor) suggestWindow;
        int count = acc.getCombatant$suggestions().size();
        if (count == 0) return;
        int nativeVisible = Math.max(1, acc.getCombatant$area().getHeight() / 12);
        acc.setCombatant$inWindowIndex(Math.clamp(start, 0, Math.max(0, count - nativeVisible)));
        if (selection >= 0 && selection < count) acc.setCombatant$selection(selection);
    }
    void applySuggestion(int idx) {
        Minecraft mc = Minecraft.getInstance();
        if (!(ClientScreen.current() instanceof ChatScreen chatScreen)) return;
        EditBox field = ((ChatScreenAccessor) chatScreen).getChatField();
        if (field == null) return;

        if (idx < 0 || idx >= suggestEntries.size()) return;
        com.mojang.brigadier.suggestion.Suggestion suggestion = suggestEntries.get(idx);
        String current = field.getValue();
        try {
            String applied = suggestion.apply(current);
            field.setValue(applied);
            setCursorSafe(field, Math.min(applied.length(), suggestion.getRange().getStart() + suggestion.getText().length()));
            suggestCurrentSelection = idx;
            applySuggestionWindowState(suggestCurrentStart, suggestCurrentSelection);
        } catch (Exception e) {
            DebugLog.warnOnChange("betterchat.suggestion.apply", e.toString(),
                    "[BetterChat] Suggestion could not be applied: %s", e.toString());
        }
    }
    CommandSuggestorBridge.SuggestionSnapshot buildCustomSnapshot(String text, int cursor) {
        List<com.mojang.brigadier.suggestion.Suggestion> suggestions = CommandManager.suggest(text, cursor);
        if (suggestions == null || suggestions.isEmpty()) return null;
        List<String> texts = new ArrayList<>(suggestions.size());
        for (com.mojang.brigadier.suggestion.Suggestion s : suggestions) {
            texts.add(s.getText());
        }
        int selection = 0;
        int start = 0;
        int visible = Math.min(5, Math.max(1, suggestions.size()));
        return new CommandSuggestorBridge.SuggestionSnapshot(0, 0, 0, 0, texts, suggestions, selection, start, visible);
    }

    @SuppressWarnings("unused")
    void setSuggestionContext(ChatScreen screen, GuiGraphicsExtractor context, int mouseX, int mouseY) {
        storedScreen = screen;
    }
    char commandPrefix(String text) {
        if (text == null) return 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (c == '/' || c == '@') return c;
            return 0;
        }
        return 0;
    }
    boolean refreshSuggestionsIfNeeded(String text, int cursor, int selStart, int selEnd) {
        if (text.equals(lastSuggestInput)
                && cursor == lastSuggestCursor
                && selStart == lastSuggestSelStart
                && selEnd == lastSuggestSelEnd) {
            return false;
        }
        lastSuggestInput = text;
        lastSuggestCursor = cursor;
        lastSuggestSelStart = selStart;
        lastSuggestSelEnd = selEnd;
        return true;
    }
    void resetSuggestionTracking() {
        lastSuggestInput = "";
        lastSuggestCursor = -1;
        lastSuggestSelStart = -1;
        lastSuggestSelEnd = -1;
        lastSnapshot = null;
        lastSuggestionHash = 0;
        suggestWindow = null;
        suggestEntries = Collections.emptyList();
        suggestRowsX = suggestRowsY = suggestRowsW = suggestRowsH = 0f;
        suggestCurrentStart = -1;
        suggestCurrentSelection = -1;
        suggestAppearProgress = 0f;
    }
    void renderSuggestions(VisorChatPainter paint, VisorChatInputPresenter input, VisorChatProjection projection, VisorChatMouse mouse, float lastFontSizeForUi) {
        boolean wasSuggestActive = suggestActive;
        suggestActive = false;
        suggestHasScrollbar = false;
        if (storedScreen == null || BetterChatSearch.isActive() || !input.hasBounds()) { suggestDraggingScrollbar = false; return; }
        EditBox field = ((ChatScreenAccessor) storedScreen).getChatField();
        String text = field != null ? field.getValue() : null;
        if (field == null || text == null || text.isEmpty()) {
            storedScreen = null;
            resetSuggestionTracking();
            return;
        }

        BetterChat settings = BetterChat.get();
        if (settings != null && settings.passwordPrivacy() && ChatPasswordHeuristics.sensitiveRange(text) != null) {
            suggestDraggingScrollbar = false;
            resetSuggestionTracking();
            return;
        }

        int cursor = field.getCursorPosition();
        int selStart = selectionStart(field, cursor);
        int selEnd = selectionEnd(field, cursor);

        char prefix = commandPrefix(text);
        if (prefix == 0) {
            storedScreen = null;
            resetSuggestionTracking();
            return;
        }

        boolean inputChanged = refreshSuggestionsIfNeeded(text, cursor, selStart, selEnd);
        boolean windowChanged = false;
        if (prefix == '/') {
            windowChanged = CommandSuggestorBridge.peekWindow(storedScreen) != CommandSuggestorBridge.lastWindow();
        }
        if (inputChanged || windowChanged || lastSnapshot == null || prefix == '/' && CommandSuggestorBridge.peekWindow(storedScreen) != null) {
            if (prefix == '@') {
                lastSnapshot = buildCustomSnapshot(text, cursor);
            } else {
                lastSnapshot = CommandSuggestorBridge.snapshot(storedScreen);
            }
        }
        CommandSuggestorBridge.SuggestionSnapshot snap = lastSnapshot;
        if (snap == null) {
            storedScreen = null;
            resetSuggestionTracking();
            return;
        }
        if (prefix == '@') {
            suggestWindow = null;
        }

        int hash = snap.texts().hashCode() ^ snap.selection() ^ snap.startIndex();
        boolean snapshotChanged = hash != lastSuggestionHash;
        if (snapshotChanged) {
            lastSuggestionHash = hash;
        }
        suggestEntries = snap.suggestions();

        int total = snap.texts().size();
        float baseFont = Math.max(10f, lastFontSizeForUi * 0.95f);
        float itemH = baseFont + 6f;
        int visible = Math.min(Math.min(5, total), Math.max(1, (int) ((input.y() - projection.logicalBounds().y() - 10f) / itemH)));
        int scrollable = Math.max(0, total - visible);

        if (snapshotChanged) {
            suggestCurrentStart = Math.clamp(snap.startIndex(), 0, scrollable);
            suggestCurrentSelection = Math.clamp(snap.selection(), 0, Math.max(0, total - 1));
        }
        if (suggestCurrentStart < 0) {
            suggestCurrentStart = Math.clamp(snap.startIndex(), 0, scrollable);
        } else {
            suggestCurrentStart = Math.clamp(suggestCurrentStart, 0, scrollable);
        }
        if (suggestCurrentSelection < 0) {
            suggestCurrentSelection = Math.clamp(snap.selection(), 0, Math.max(0, total - 1));
        } else {
            suggestCurrentSelection = Math.clamp(suggestCurrentSelection, 0, Math.max(0, total - 1));
        }
        suggestWindow = prefix == '/' ? CommandSuggestorBridge.lastWindow() : null;


        float h = itemH * visible + 6f;
        float x;
        float w;
        float y;

        x = input.x();
        float needed = textWidthRange(snap.texts(), suggestCurrentStart, visible, baseFont) + 18f;
        w = Math.min(input.width(), Math.max(140f, needed));
        y = Math.max(projection.logicalBounds().y(), input.y() - h - 4f);

        if (w <= 2f || h <= 2f || snap.texts().isEmpty()) {
            storedScreen = null;
            return;
        }

        boolean hasScrollbar = total > visible;
        float scrollbarReserve = hasScrollbar ? 16f : 0f;
        float maxTextWidth = textWidthRange(snap.texts(), suggestCurrentStart, visible, baseFont);
        w = Math.min(input.width(), Math.max(w, maxTextWidth + 18f + scrollbarReserve));
        x = input.x();

        if (!wasSuggestActive) {
            suggestAppearProgress = 0f;
        }
        suggestAppearProgress = ScalarInterpolation.stepByRateIeee(
                suggestAppearProgress,
                1f,
                FastFps.frameTiming().frameDeltaSeconds(),
                12.0f
        );
        suggestAppearProgress = ScalarInterpolation.snapWithinIeee(suggestAppearProgress, 1f, 0.015f);
        float suggestEase = Easing.IN_OUT_CUBIC.applyClampedIeee(suggestAppearProgress);
        float suggestOffsetY = (1f - suggestEase) * 7f;
        float visualY = y + suggestOffsetY;

        float blurAlpha = settings == null ? suggestEase : settings.blurOpacity() * suggestEase;
        paint.drawBlurredPanel(x, visualY, w, h, suggestEase, blurAlpha, true);

        float trackW = hasScrollbar ? 8.0f : 0f;
        float trackX = x + w - trackW - 5f;
        float trackY = y + 3.5f;
        float trackH = h - 7f;
        float thumbH = hasScrollbar ? Math.max(18f, trackH * ((float) visible / (float) total)) : 0f;
        float thumbY = hasScrollbar ? trackY + (trackH - thumbH) * ((float) suggestCurrentStart / (float) (Math.max(1, total - visible))) : trackY;
        float rowX = x + 3f;
        float rowY = y + 3f;
        float rowW = Math.max(0f, (hasScrollbar ? trackX - 3f : x + w - 3f) - rowX);
        float rowH = visible * itemH;

        try (var clip = VisorChatProjection.clip(x, visualY, w, h)) {
        for (int i = 0; i < visible; i++) {
            int idx = suggestCurrentStart + i;
            if (idx < 0 || idx >= snap.texts().size()) break;
            float rowEase = staggeredAppear(suggestAppearProgress, i, visible);
            float top = rowY + i * itemH + suggestOffsetY;
            boolean hoverRow = rowEase > 0.90f && mouse.valid() &&
                    mouse.fx() >= rowX && mouse.fx() <= rowX + rowW &&
                    mouse.fy() >= top && mouse.fy() <= top + itemH;
            if (hoverRow || idx == suggestCurrentSelection) {
                paint.drawHover(rowX, top + 0.6f, rowW, itemH - 1.2f, rowEase);
            }
            float textH = BetterChatTextSupport.height(BetterChatTextSupport.montserratMedium(), baseFont);
            float textY = top + (itemH - textH) * 0.5f;
            paint.drawText(
                    BetterChatTextSupport.montserratMedium(),
                    fitText(BetterChatTextSupport.montserratMedium(), snap.texts().get(idx), baseFont, Math.max(1f, rowW - 14f)),
                    rowX + 4f + (1f - rowEase) * 5f,
                    textY,
                    baseFont,
                    mulAlpha(theme().textPrimary(), rowEase * suggestEase),
                    true
            );
        }
        }

        if (hasScrollbar) {
            boolean hotScroll = suggestDraggingScrollbar || (mouse.valid()
                    && mouse.fx() >= trackX - 4f && mouse.fx() <= trackX + trackW + 4f
                    && mouse.fy() >= trackY + suggestOffsetY - 4f && mouse.fy() <= trackY + suggestOffsetY + trackH + 4f);
            if (hotScroll) {
                SystemCursor.set(SystemCursor.CursorType.SCROLL);
            }
            paint.drawScrollbar(trackX, trackY + suggestOffsetY, trackW, trackH, thumbY + suggestOffsetY, thumbH, Math.round((hotScroll ? 0xB0 : 0x88) * suggestEase), Math.round((hotScroll ? 0xFF : 0xD8) * suggestEase));
        }

        suggestActive = true;
        suggestX = x;
        suggestY = visualY;
        suggestW = w;
        suggestH = h;
        suggestItemH = itemH;
        suggestRowsX = rowX;
        suggestRowsY = rowY + suggestOffsetY;
        suggestRowsW = rowW;
        suggestRowsH = rowH;
        suggestStart = suggestCurrentStart;
        suggestVisible = visible;
        suggestTotal = total;
        suggestWindow = prefix == '/' ? CommandSuggestorBridge.lastWindow() : null;
        suggestHasScrollbar = hasScrollbar;
        suggestTrackX = trackX;
        suggestTrackY = trackY + suggestOffsetY;
        suggestTrackW = trackW;
        suggestTrackH = trackH;
        suggestThumbH = thumbH;
        if (!hasScrollbar) suggestDraggingScrollbar = false;
        storedScreen = null;
    }
    float textWidthRange(List<String> list, int start, int count, float fontSize) {
        float max = 0f;
        for (int i = 0; i < count; i++) {
            int idx = start + i;
            if (idx < 0 || idx >= list.size()) break;
            max = Math.max(max, BetterChatTextSupport.width(BetterChatTextSupport.montserratMedium(), list.get(idx), fontSize));
        }
        return max;
    }

    void close() {
        storedScreen = null;
        suggestActive = false;
        suggestHasScrollbar = false;
        suggestDraggingScrollbar = false;
        resetSuggestionTracking();
    }

    boolean onKey(int key) {
        if (!suggestActive || suggestWindow != null || suggestEntries.isEmpty()) return false;
        if (!(ClientScreen.current() instanceof ChatScreen screen)) return false;
        EditBox field = ((ChatScreenAccessor) screen).getChatField();
        if (field == null || !field.getValue().equals(lastSuggestInput)) return false;
        if (key == combatant.client.input.InputKeys.TAB) {
            applySuggestion(suggestCurrentSelection);
            return true;
        }
        if (key != combatant.client.input.InputKeys.UP && key != combatant.client.input.InputKeys.DOWN) return false;
        int step = key == combatant.client.input.InputKeys.UP ? -1 : 1;
        suggestCurrentSelection = Math.floorMod(suggestCurrentSelection + step, suggestTotal);
        if (suggestCurrentSelection < suggestCurrentStart) suggestCurrentStart = suggestCurrentSelection;
        if (suggestCurrentSelection >= suggestCurrentStart + suggestVisible) suggestCurrentStart = suggestCurrentSelection - suggestVisible + 1;
        return true;
    }

    boolean onScroll(double x, double y, double delta) {
        if (!isInsideSuggestWindow(x, y)) return false;
        int step = delta > 0 ? -1 : 1;
        suggestCurrentStart = Math.clamp(suggestCurrentStart + step, 0, Math.max(0, suggestTotal - suggestVisible));
        applySuggestionWindowState(suggestCurrentStart, suggestCurrentSelection);
        return true;
    }

    boolean onButton(double x, double y, boolean left, boolean pressed) {
        if (suggestDraggingScrollbar) {
            if (left && !pressed) suggestDraggingScrollbar = false;
            return true;
        }
        if (isInsideSuggestScrollbar(x, y)) {
            if (left && pressed) {
                suggestDraggingScrollbar = true;
                scrollSuggestToPosition(y);
            }
            return true;
        }
        if (isInsideSuggestRows(x, y)) {
            if (left && pressed) {
                for (int row = suggestVisible - 1; row >= 0; row--) {
                    float ease = staggeredAppear(suggestAppearProgress, row, suggestVisible);
                    float top = suggestRowsY + row * suggestItemH;
                    if (ease > 0.90f && y >= top && y < top + suggestItemH) {
                        applySuggestion(suggestStart + row);
                        break;
                    }
                }
            }
            return true;
        }
        return isInsideSuggestWindow(x, y);
    }

    boolean onMove(double x, double y) {
        if (suggestDraggingScrollbar) {
            scrollSuggestToPosition(y);
            return true;
        }
        return isInsideSuggestWindow(x, y);
    }
}
