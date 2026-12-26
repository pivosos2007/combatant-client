/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.chat.BetterChatInputLayout.InputLine;
import combatant.client.features.gui.chat.BetterChatInputLayout.Span;
import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.notification.NotificationChannels;
import combatant.client.notification.ClientNotificationChannel;
import combatant.client.notification.NotificationMessage;
import combatant.client.mixins.accessors.ChatScreenAccessor;
import combatant.client.runtime.animation.clock.FrameAnimationClock.VisualSource;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextBackendPreference;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.chat.ChatPasswordHeuristics;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.GuiTextCaret;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;

import static combatant.client.features.gui.chat.VisorChatSupport.fitText;
import static combatant.client.features.gui.chat.VisorChatSupport.mulAlpha;
import static combatant.client.features.gui.chat.VisorChatSupport.selectionEnd;
import static combatant.client.features.gui.chat.VisorChatSupport.selectionStart;
import static combatant.client.features.gui.chat.VisorChatSupport.setCursorSafe;
import static combatant.client.features.gui.chat.VisorChatSupport.withAlpha;
import static combatant.client.features.theme.Theme.theme;

final class VisorChatInputPresenter {
    private static final int MAX_MESSAGE_CHARS = 256;
    private static final float SEARCH_ICON_WIDTH = 25f;
    private static final float SEARCH_ICON_HEIGHT = 20f;
    float inputBoxX = 0f, inputBoxY = 0f, inputBoxW = 0f, inputBoxH = 0f;
    boolean hasInputBox = false;
    float inputTextX = 0f, inputTextY = 0f, inputTextW = 0f;
    float inputLineHeight = 0f;
    String inputTextSnapshot = "";
    List<InputLine> inputLinesSnapshot = List.of();
    boolean inputSearchSnapshot = false;
    boolean inputCaretDragging = false;

    boolean passwordReveal = false;
    float passwordRevealProgress = 0f;
    String passwordInputSnapshot = "";
    boolean searchHit = false;
    float searchRectX = 0f, searchRectY = 0f, searchRectW = 0f, searchRectH = 0f;
    boolean searchClearHit = false;
    float searchClearX = 0f, searchClearY = 0f, searchClearW = 0f, searchClearH = 0f;
    boolean searchHotkeyDown = false;
    float searchHover;

    private static String tr(String key, String fallback, Object... args) {
        String value = args.length == 0 ? I18n.get(key) : I18n.get(key, args);
        return value == null || value.equals(key) ? (args.length == 0 ? fallback : String.format(fallback, args)) : value;
    }

    static String formatSearchChipLabel(boolean busy, boolean completed, int matches) {
        if (busy) return tr("better_chat.search.searching", "Searching...");
        if (!completed) return tr("better_chat.search.label", "Search");
        if (matches <= 0) return tr("better_chat.search.no_matches", "No matches");
        return tr("better_chat.search.matches", "%d matches", matches);
    }

    void updateSearchHotkey(Minecraft mc, boolean chatOpen) {
        if (!chatOpen || mc == null || mc.getWindow() == null) {
            searchHotkeyDown = false;
            return;
        }

        boolean ctrl = combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.LEFT_CONTROL)
                || combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.RIGHT_CONTROL);

        boolean f = combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.F);

        boolean down = ctrl && f;

        if (down && !searchHotkeyDown) {
            toggleSearchMode();
        }

        searchHotkeyDown = down;
    }
    void toggleSearchMode() {
        if (BetterChatSearch.isActive() || BetterChatSearch.hasQuery()) {
            BetterChatSearch.deactivate();
        } else {
            BetterChatSearch.setActive(true);
        }
    }
    private String wrappedText = "";
    private float wrappedFontSize = -1f, wrappedWidth = -1f;
    private long wrappedFontGeneration = -1L, wrappedPrivacyRevision = -1L;
    private ChatPasswordHeuristics.SensitiveRange wrappedSensitive;
    private RuntimeTextLayout.RasterContext wrappedRasterContext;
    private List<InputLine> wrappedLines = List.of();
    private InputLine mouseCaretLine;
    private RuntimeTextLayout.CaretLayout.Hit mouseCaret;

    private List<InputLine> wrap(String text, float fontSize, float width,
                                 ChatPasswordHeuristics.SensitiveRange sensitive, boolean renderContext) {
        var rasterContext = RuntimeTextLayout.rasterContext();
        long fontGeneration = Fonts.generation();
        long privacyRevision = NameProtect.revision();
        if (!text.equals(wrappedText) || fontSize != wrappedFontSize || width != wrappedWidth
                || fontGeneration != wrappedFontGeneration || privacyRevision != wrappedPrivacyRevision
                || !Objects.equals(sensitive, wrappedSensitive)
                || renderContext && !rasterContext.equals(wrappedRasterContext)) {
            List<InputLine> next = BetterChatInputLayout.wrap(text, fontSize, width, sensitive);
            wrappedText = text;
            wrappedFontSize = fontSize;
            wrappedWidth = width;
            wrappedFontGeneration = fontGeneration;
            wrappedPrivacyRevision = privacyRevision;
            wrappedSensitive = sensitive;
            wrappedRasterContext = rasterContext;
            wrappedLines = next;
            mouseCaretLine = null;
            mouseCaret = null;
        }
        return wrappedLines;
    }

    private static ChatPasswordHeuristics.SensitiveRange sensitiveRange(String text, boolean search) {
        BetterChat cfg = BetterChat.get();
        return !search && cfg != null && cfg.passwordPrivacy()
                ? ChatPasswordHeuristics.sensitiveRange(text) : null;
    }

    float reserveHeight(float fontSize, float boxW) {
        if (!(ClientScreen.current() instanceof ChatScreen screen)) return Math.max(36f, fontSize + 16f);
        EditBox field = ((ChatScreenAccessor) screen).getChatField();
        if (field == null) return Math.max(36f, fontSize + 16f);
        boolean search = BetterChatSearch.isActive();
        String text = search ? BetterChatSearch.getText() : field.getValue();
        float reserve = (!search && text.length() >= MAX_MESSAGE_CHARS - 20 ? 34f : 0f)
                + (search || BetterChatSearch.hasQuery() ? (BetterChatSearch.hasQuery() || BetterChatSearch.isBusy() ? 114f : 74f) : 0f);
        float width = Math.max(32f, boxW - 24f - SEARCH_ICON_WIDTH - 8f - reserve);
        return Math.max(36f, Math.max(1, wrap(text, fontSize, width, sensitiveRange(text, search), false).size()) * (fontSize + 2f) + 14f);
    }

    void renderInput(VisorChatPainter paint, VisorChatViewState VIEW, VisorChatMouse mouse, float fontSize, float boxW, float x, float inputY) {
        if (!(ClientScreen.current() instanceof ChatScreen chatScreen)) return;
        EditBox field = ((ChatScreenAccessor) chatScreen).getChatField();
        if (field == null) return;

        String fieldText = field.getValue();
        boolean searchMode = BetterChatSearch.isActive();
        String text = searchMode ? BetterChatSearch.getText() : fieldText;
        int cursor = searchMode ? text.length() : field.getCursorPosition();
        int selStart = searchMode ? cursor : selectionStart(field, cursor);
        int selEnd = searchMode ? cursor : selectionEnd(field, cursor);

        BetterChat cfg = BetterChat.get();
        float blurOpacity = cfg != null ? cfg.blurOpacity() : 1f;
        ChatPasswordHeuristics.SensitiveRange sensitiveRange = sensitiveRange(fieldText, searchMode);

        float padX = 12f;
        float padY = 7f;
        float lineHeight = fontSize + 2f;
        float iconGap = 8f;
        float searchBoxW = SEARCH_ICON_WIDTH;
        float searchBoxH = SEARCH_ICON_HEIGHT;
        float counterReserve = (!searchMode && text.length() >= MAX_MESSAGE_CHARS - 20) ? 34f : 0f;
        float modeReserve = (searchMode || BetterChatSearch.hasQuery())
                ? (BetterChatSearch.hasQuery() || BetterChatSearch.isBusy() ? 114f : 74f) : 0f;
        float rightReserve = counterReserve + modeReserve;

        if (!searchMode && text.length() > MAX_MESSAGE_CHARS) {
            text = text.substring(0, RuntimeTextLayout.safeUtf16End(text, MAX_MESSAGE_CHARS));
            field.setValue(text);
            setCursorSafe(field, text.length());
            cursor = selStart = selEnd = text.length();
            fieldText = text;
            sensitiveRange = sensitiveRange(fieldText, false);
        }
        updatePasswordPrivacyState(fieldText, sensitiveRange);
        int remaining = searchMode ? Integer.MAX_VALUE : MAX_MESSAGE_CHARS - text.length();

        float maxLineWidth = Math.max(32f, boxW - padX * 2f - searchBoxW - iconGap - rightReserve);
        List<InputLine> lines = wrap(text, fontSize, maxLineWidth, sensitiveRange, true);
        float contentHeight = lines.size() * lineHeight;
        float h = Math.max(36f, contentHeight + padY * 2f);
        inputBoxX = x;
        inputBoxY = inputY;
        inputBoxW = boxW;
        inputBoxH = h;
        hasInputBox = true;

        paint.drawBlurredPanel(x, inputY, boxW, h, 1f, blurOpacity, false);

        float searchX = x + padX;
        float searchY = inputY + (h - searchBoxH) * 0.5f;
        renderSearchIcon(paint, VIEW, mouse, searchX, searchY, searchBoxW, searchBoxH, BetterChatSearch.isActive(), BetterChatSearch.hasQuery());
        searchRectX = searchX;
        searchRectY = searchY;
        searchRectW = searchBoxW;
        searchRectH = searchBoxH;
        searchHit = true;

        float textX = searchX + searchBoxW + iconGap;
        float textClipW = Math.max(20f, x + boxW - padX - textX - rightReserve);

        inputTextX = textX;
        inputTextY = inputY + padY;
        inputTextW = textClipW;
        inputLineHeight = lineHeight;
        inputTextSnapshot = text;
        inputLinesSnapshot = lines;
        inputSearchSnapshot = searchMode;

        TextRenderer tr = BetterChatTextSupport.montserratMedium();
        float textScale = BetterChatTextSupport.scale(fontSize);
        try (var clip = VisorChatProjection.clip(textX, inputY, textClipW, h)) {
        int min = Math.min(selStart, selEnd);
        int max = Math.max(selStart, selEnd);
        if (max > min) {
            for (int i = 0; i < lines.size(); i++) {
                InputLine line = lines.get(i);
                int lineStart = line.start();
                int lineEnd = line.end();
                int selA = Math.max(min, lineStart);
                int selB = Math.min(max, lineEnd);
                if (selB > selA) {
                    float sy = inputY + padY + i * lineHeight;
                    line.selection(selA, selB, (left, right) -> {
                        float selX = textX + left;
                        float selW = right - left;
                        paint.drawBlur(selX, sy, selW, lineHeight, blurOpacity);
                        paint.drawRect(selX, sy, selW, lineHeight, withAlpha(theme().accent(), 0x72));
                    });
                }
            }
        }

        if (tr != null) {
            tr.begin(textScale, false, false, TextBackendPreference.MSDF);
            float textH = (float) tr.getHeight(false);
            tr.end();
            float textYOffset = (lineHeight - textH) * 0.5f;
            float lineY = inputY + padY + textYOffset;
            if (text.isEmpty()) {
                paint.drawText(tr, searchMode
                                ? tr("better_chat.search.placeholder", "Search chat...")
                                : tr("better_chat.input.placeholder", "Message..."),
                        textX, lineY, fontSize, theme().textMuted(), true);
            } else {
                for (InputLine line : lines) {
                    renderInputLine(paint, tr, line, textX, lineY, fontSize, lineHeight);
                    lineY += lineHeight;
                }
            }
        }

        int caretLine = BetterChatInputLayout.visualLineForCursor(lines, cursor);
        boolean leadingAffinity = false;
        if (mouseCaret != null && mouseCaret.offset() == cursor) {
            int hitLine = lines.indexOf(mouseCaretLine);
            if (hitLine >= 0) {
                caretLine = hitLine;
                leadingAffinity = mouseCaret.leadingAffinity();
            }
        } else {
            mouseCaretLine = null;
            mouseCaret = null;
        }
        float caretX = textX + lines.get(caretLine).position(cursor, leadingAffinity);
        float caretY = inputY + padY + caretLine * lineHeight;
        float caretPulse = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.cos(System.nanoTime() * 1e-9 * Math.PI * 2));
        {
            float glyphHeight = tr != null ? LayoutRender2D.textHeight(tr, fontSize) : fontSize;
            float caretHeight = GuiTextCaret.height(fontSize, glyphHeight);
            paint.drawRect(caretX, caretY + (lineHeight - caretHeight) * 0.5f,
                    GuiTextCaret.width(fontSize), caretHeight,
                    mulAlpha(theme().textPrimary(), caretPulse));
        }
        }

        if (BetterChatSearch.isActive() || BetterChatSearch.hasQuery()) {
            boolean busy = BetterChatSearch.isBusy();
            boolean hasQuery = BetterChatSearch.hasQuery();
            String q = formatSearchChipLabel(busy, BetterChatSearch.hasCompletedQuery(), BetterChatSearch.matchCount());
            TextRenderer chipRenderer = BetterChatTextSupport.interRegular();
            float chipFont = Math.max(10f, fontSize * 0.72f);
            float clearSize = hasQuery ? 14f : 0f;
            float clearGap = hasQuery ? 4f : 0f;
            String chipText = fitText(chipRenderer, q, chipFont, Math.max(36f, boxW * 0.30f));
            float textW = BetterChatTextSupport.width(chipRenderer, chipText, chipFont);
            float textH = BetterChatTextSupport.height(chipRenderer, chipFont);
            float chipW = textW + 14f + clearGap + clearSize;
            float chipH = Math.min(22f, h - 8f);
            float chipX = x + boxW - padX - chipW - counterReserve;
            float chipY = inputY + (h - chipH) * 0.5f;
            paint.drawRect(chipX, chipY, chipW, chipH,
                    withAlpha(theme().accentSoft(), BetterChatSearch.isActive() ? 0x66 : 0x40));
            paint.drawRect(chipX, chipY + chipH - 1f, chipW, 1f,
                    withAlpha(theme().accent(), hasQuery && BetterChatSearch.matchCount() == 0 && !busy ? 0x99 : 0x66));
            paint.drawText(chipRenderer, chipText, chipX + 7f, chipY + (chipH - textH) * 0.5f, chipFont,
                    hasQuery ? theme().textPrimary() : theme().textMuted(), false);
            if (hasQuery) {
                float cx = chipX + 7f + textW + clearGap;
                float cy = chipY + (chipH - clearSize) * 0.5f;
                searchClearX = cx;
                searchClearY = cy;
                searchClearW = clearSize;
                searchClearH = clearSize;
                searchClearHit = true;
                boolean clearHot = mouse.valid() && mouse.fx() >= cx && mouse.fx() <= cx + clearSize
                        && mouse.fy() >= cy && mouse.fy() <= cy + clearSize;
                if (clearHot) paint.drawRect(cx, cy, clearSize, clearSize, withAlpha(theme().accent(), 0x44));
                float xW = BetterChatTextSupport.width(chipRenderer, "\u00d7", chipFont);
                paint.drawText(chipRenderer, "\u00d7", cx + (clearSize - xW) * 0.5f, chipY + (chipH - textH) * 0.5f,
                        chipFont, clearHot ? theme().textPrimary() : theme().textMuted(), false);
            }
        }

        if (!searchMode && remaining <= 20) {
            String remStr = String.valueOf(Math.max(0, remaining));
            float remSize = fontSize * 0.74f;
            int remColor = remaining <= 5 ? withAlpha(theme().accent(), 0xFF) : withAlpha(theme().textMuted(), 0xCC);
            paint.drawText(BetterChatTextSupport.montserratMedium(), remStr, searchX + 2.0f,
                    inputY + h + 3.0f,
                    remSize, remColor, false);
        }
    }
    private void updatePasswordPrivacyState(String fieldText, ChatPasswordHeuristics.SensitiveRange range) {
        if (range == null) {
            passwordReveal = false;
            passwordRevealProgress = 0f;
            passwordInputSnapshot = "";
            return;
        }

        String current = fieldText == null ? "" : fieldText;
        if (!current.equals(passwordInputSnapshot)) {

            passwordReveal = false;
            passwordRevealProgress = 0f;
            passwordInputSnapshot = current;
        }
        passwordRevealProgress = ScalarInterpolation.stepByRateIeee(
                passwordRevealProgress,
                passwordReveal ? 1f : 0f,
                FastFps.frameTiming().frameDeltaSeconds(),
                12.0f
        );
        passwordRevealProgress = ScalarInterpolation.snapWithinIeee(passwordRevealProgress, passwordReveal ? 1f : 0f, 0.015f);
    }
    void resetPasswordPrivacy() {
        passwordReveal = false;
        passwordRevealProgress = 0f;
        passwordInputSnapshot = "";
    }
    void renderInputLine(VisorChatPainter paint, TextRenderer tr, InputLine line,
                         float textX, float lineY, float fontSize, float lineHeight) {
        float cursorX = textX;
        for (Span span : line.spans()) {
            if (!span.source().sensitive()) {
                paint.drawLayout(tr, span.layout(), cursorX, lineY, fontSize, theme().textPrimary(), true);
            } else {
                float easedReveal = passwordReveal ? Easing.SMOOTHSTEP.applyClampedIeee(passwordRevealProgress) : 0f;
                if (easedReveal > 0.01f) {
                    int textAlpha = Math.round(255f * easedReveal);
                    paint.drawLayout(tr, span.layout(), cursorX, lineY, fontSize,
                            withAlpha(theme().textPrimary(), textAlpha), true);
                }
                float maskAlpha = 1f - easedReveal;
                if (maskAlpha > 0.01f) {
                    float maskPadX = 3.5f;
                    float maskH = Math.max(12f, fontSize * 0.88f);
                    float maskY = lineY + (lineHeight - maskH) * 0.5f;
                    float maskW = Math.max(22f, Math.max(1f, span.width()) + maskPadX * 2f);
                    drawPasswordPrivacyMask(paint, cursorX - maskPadX, maskY, maskW, maskH, maskAlpha);
                }
            }
            cursorX += span.width();
        }
    }
    void drawPasswordPrivacyMask(VisorChatPainter paint, float x, float y, float w, float h, float alpha) {
        paint.drawRect(x, y, w, h, mulAlpha(0xFF101820, alpha));
        paint.drawRect(x, y + h - 1f, w, 1f, mulAlpha(theme().accent(), alpha * 0.8f));
        float phase = FastFps.frameTiming().phase(0.00022f, VisualSource.FRAME) % 1f;
        float highlightW = Math.min(w, Math.max(5f, w * 0.16f));
        float left = Math.max(x, x + (w + highlightW) * phase - highlightW);
        float right = Math.min(x + w, x + (w + highlightW) * phase);
        paint.drawRect(left, y + 1f, Math.max(0f, right - left), Math.max(0f, h - 2f), mulAlpha(theme().accentSoft(), alpha * 0.22f));
    }
    void renderSearchIcon(VisorChatPainter paint, VisorChatViewState VIEW, VisorChatMouse mouse, float x, float y, float w, float h, boolean active, boolean hasQuery) {
        boolean hover = mouse.valid() && mouse.fx() >= x && mouse.fx() <= x + w && mouse.fy() >= y && mouse.fy() <= y + h;
        searchHover = VIEW.approach(searchHover, hover || active ? 1f : 0f, 15f);
        float a = 1f;
        paint.drawRect(x, y, w, h, VisorChatPainter.alpha(theme().accent(), (0.05f + 0.14f * searchHover) * a));
        if (hasQuery || active || searchHover > 0.01f) {
            paint.drawRect(x, y + h - 1f, w, 1f, VisorChatPainter.alpha(theme().accent(), (active || hasQuery ? 0.9f : searchHover * 0.6f) * a));
        }
        TextRenderer icons = BuiltinFontCatalog.ICONS.renderer(BetterChatTextSupport.interRegular());
        float iconSize = h * 0.50f;
        float iconW = BetterChatTextSupport.width(icons, "s", iconSize);
        float iconH = BetterChatTextSupport.height(icons, iconSize);
        paint.drawText(icons, "s", x + (w - iconW) * 0.5f, y + (h - iconH) * 0.5f, iconSize,
                mulAlpha(theme().textPrimary(), 0.65f + 0.35f * searchHover), false);
    }
    boolean isInsideInputText(double x, double y) {
        return hasInputBox
                && x >= inputTextX
                && x <= inputTextX + inputTextW
                && y >= inputBoxY
                && y <= inputBoxY + inputBoxH;
    }
    int inputCaretIndexAt(VisorChatProjection projection, double mouseX, double mouseY) {
        try (var ignored = RenderWarpStack.push(projection.warp())) {
            return inputCaretIndexAtLocal(mouseX, mouseY);
        }
    }
    int inputCaretIndexAtLocal(double mouseX, double mouseY) {
        String text = inputTextSnapshot == null ? "" : inputTextSnapshot;
        List<InputLine> lines = inputLinesSnapshot;
        if (lines == null || lines.isEmpty()) return 0;

        float lineHeight = Math.max(1f, inputLineHeight);
        int lineIndex = Math.clamp((int) Math.floor((mouseY - inputTextY) / lineHeight), 0, lines.size() - 1);
        InputLine line = lines.get(lineIndex);

        float localX = (float) (mouseX - inputTextX);
        var hit = line.hit(localX);
        int offset = RuntimeTextLayout.safeUtf16End(text, hit.offset());
        mouseCaretLine = line;
        mouseCaret = new RuntimeTextLayout.CaretLayout.Hit(offset, hit.leadingAffinity());
        return offset;
    }
    void togglePasswordRevealFromBind() {
        BetterChat cfg = BetterChat.get();
        if (cfg == null || !cfg.passwordPrivacy()) {
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisorChatInputPresenter.class, NotificationMessage.Severity.WARNING, I18n.get("better_chat.password.privacy_disabled")));
            return;
        }
        if (!(ClientScreen.current() instanceof ChatScreen chatScreen)) return;

        EditBox field = ((ChatScreenAccessor) chatScreen).getChatField();
        if (field == null) return;

        String current = field.getValue();
        ChatPasswordHeuristics.SensitiveRange range = ChatPasswordHeuristics.sensitiveRange(current);
        if (range == null) {
            passwordReveal = false;
            passwordRevealProgress = 0f;
            passwordInputSnapshot = current == null ? "" : current;
            NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisorChatInputPresenter.class, NotificationMessage.Severity.INFO, I18n.get("better_chat.password.nothing_hidden")));
            return;
        }

        passwordReveal = !current.equals(passwordInputSnapshot) || !passwordReveal;
        passwordInputSnapshot = current == null ? "" : current;
        NotificationChannels.publish(ClientNotificationChannel.class, NotificationMessage.message(VisorChatInputPresenter.class, NotificationMessage.Severity.INFO, I18n.get(passwordReveal
                ? "better_chat.password.revealed"
                : "better_chat.password.hidden")));
    }

    void resetFrame() {
        hasInputBox = false;
        searchHit = false;
        searchClearHit = false;
    }

    void close() {
        resetFrame();
        resetPasswordPrivacy();
        inputCaretDragging = false;
        inputTextSnapshot = "";
        inputLinesSnapshot = List.of();
        wrappedText = "";
        wrappedLines = List.of();
        wrappedWidth = -1f;
        wrappedSensitive = null;
        wrappedRasterContext = null;
        mouseCaretLine = null;
        mouseCaret = null;
        wrappedFontGeneration = wrappedPrivacyRevision = -1L;
        searchHotkeyDown = false;
    }

    boolean contains(double x, double y) {
        return hasInputBox && x >= inputBoxX && x <= inputBoxX + inputBoxW
                && y >= inputBoxY && y <= inputBoxY + inputBoxH;
    }

    boolean searchContains(double x, double y) {
        return searchHit && x >= searchRectX && x <= searchRectX + searchRectW
                && y >= searchRectY && y <= searchRectY + searchRectH;
    }

    boolean searchClearContains(double x, double y) {
        return searchClearHit && x >= searchClearX && x <= searchClearX + searchClearW
                && y >= searchClearY && y <= searchClearY + searchClearH;
    }

    boolean onSearchButton(double x, double y, boolean pressed) {
        if (searchClearContains(x, y)) {
            if (pressed) BetterChatSearch.clearText();
            return true;
        }
        if (searchContains(x, y)) {
            if (pressed) toggleSearchMode();
            return true;
        }
        if (searchHit && pressed) BetterChatSearch.setActive(false);
        return false;
    }

    boolean onCaretButton(VisorChatProjection projection, double x, double y, boolean pressed) {
        if (!pressed && inputCaretDragging) {
            inputCaretDragging = false;
            return true;
        }
        if (!pressed || inputSearchSnapshot || !isInsideInputText(x, y)) return false;
        if (!(ClientScreen.current() instanceof ChatScreen screen)) return false;
        EditBox field = ((ChatScreenAccessor) screen).getChatField();
        if (field == null || !field.getValue().equals(inputTextSnapshot)) return false;
        boolean extend = combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.LEFT_SHIFT)
                || combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.RIGHT_SHIFT);
        field.moveCursorTo(inputCaretIndexAt(projection, x, y), extend);
        inputCaretDragging = true;
        return true;
    }

    boolean onCaretMove(VisorChatProjection projection, double x, double y) {
        if (!inputCaretDragging || inputSearchSnapshot) return false;
        if (ClientScreen.current() instanceof ChatScreen screen) {
            EditBox field = ((ChatScreenAccessor) screen).getChatField();
            if (field != null && field.getValue().equals(inputTextSnapshot)) {
                field.moveCursorTo(inputCaretIndexAt(projection, x, y), true);
            }
        }
        return true;
    }

    boolean consumeProtectedClipboard(boolean cut) {
        BetterChat settings = BetterChat.get();
        if (settings == null || !settings.passwordPrivacy() || BetterChatSearch.isActive()) return false;
        if (!(ClientScreen.current() instanceof ChatScreen screen)) return false;
        EditBox field = ((ChatScreenAccessor) screen).getChatField();
        if (field == null) return false;
        String text = field.getValue();
        var range = ChatPasswordHeuristics.sensitiveRange(text);
        if (range == null) return false;
        int cursor = field.getCursorPosition();
        int start = selectionStart(field, cursor), end = selectionEnd(field, cursor);
        if (start >= end || !range.intersects(start, end)) return false;
        String masked = text.substring(start, Math.max(start, range.start()))
                + "•".repeat(Math.min(end, range.end()) - Math.max(start, range.start()))
                + text.substring(Math.min(end, range.end()), end);
        combatant.client.util.text.ClipboardUtil.copy(masked);
        if (cut) {
            field.setValue(text.substring(0, start) + text.substring(end));
            setCursorSafe(field, start);
            resetPasswordPrivacy();
        }
        return true;
    }
    boolean hasBounds() { return hasInputBox; }
    float x() { return inputBoxX; }
    float y() { return inputBoxY; }
    float width() { return inputBoxW; }
    float bottom() { return inputBoxY + inputBoxH; }
}
