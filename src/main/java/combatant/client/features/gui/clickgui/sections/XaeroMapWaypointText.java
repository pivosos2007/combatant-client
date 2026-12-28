/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import java.util.function.ToDoubleFunction;

/** Editable single-line text buffer with caret support for the map waypoint composer. */
final class XaeroMapWaypointText {
    private final int maxLength;
    private final StringBuilder text = new StringBuilder();
    private int caret;
    private float scrollX;
    private char pendingHighSurrogate;

    XaeroMapWaypointText(int maxLength, String initial) {
        this.maxLength = Math.max(0, maxLength);
        setText(initial);
    }

    String text() {
        return text.toString();
    }

    int length() {
        return text.length();
    }

    boolean isEmpty() {
        return text.length() == 0;
    }

    int caret() {
        return caret;
    }

    float scrollX() {
        return scrollX;
    }

    float revealCaret(float caretWidth, float textWidth, float visibleWidth) {
        float width = Math.max(1f, visibleWidth);
        scrollX = Math.clamp(scrollX, Math.max(0f, caretWidth - width), Math.max(0f, caretWidth));
        scrollX = Math.min(scrollX, Math.max(0f, textWidth - width));
        return scrollX;
    }

    void setText(String value) {
        clear();
        if (value != null && maxLength > 0) {
            int end = Math.min(value.length(), maxLength);
            if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) end--;
            text.append(value, 0, end);
        }
        caret = text.length();
    }

    void setCaret(int index) {
        caret = Math.max(0, Math.min(text.length(), index));
        if (caret > 0 && caret < text.length() && Character.isLowSurrogate(text.charAt(caret))) caret--;
    }

    boolean insert(char chr) {
        char high = pendingHighSurrogate;
        pendingHighSurrogate = 0;
        if (Character.isISOControl(chr) || text.length() >= maxLength) return false;
        if (Character.isHighSurrogate(chr)) {
            if (text.length() + 2 > maxLength) return false;
            pendingHighSurrogate = chr;
            return true;
        }
        if (Character.isLowSurrogate(chr)) {
            if (high == 0 || text.length() + 2 > maxLength) return false;
            text.insert(caret, high);
            caret++;
        }
        text.insert(caret, chr);
        caret++;
        return true;
    }

    boolean backspace() {
        pendingHighSurrogate = 0;
        if (caret <= 0 || text.length() == 0) return false;
        int start = text.offsetByCodePoints(caret, -1);
        text.delete(start, caret);
        caret = start;
        return true;
    }

    boolean delete() {
        pendingHighSurrogate = 0;
        if (caret >= text.length()) return false;
        text.delete(caret, text.offsetByCodePoints(caret, 1));
        return true;
    }

    boolean moveLeft() {
        pendingHighSurrogate = 0;
        if (caret <= 0) return false;
        caret = text.offsetByCodePoints(caret, -1);
        return true;
    }

    boolean moveRight() {
        pendingHighSurrogate = 0;
        if (caret >= text.length()) return false;
        caret = text.offsetByCodePoints(caret, 1);
        return true;
    }

    boolean home() {
        pendingHighSurrogate = 0;
        if (caret == 0) return false;
        caret = 0;
        return true;
    }

    boolean end() {
        pendingHighSurrogate = 0;
        if (caret == text.length()) return false;
        caret = text.length();
        return true;
    }

    void clear() {
        text.setLength(0);
        caret = 0;
        scrollX = 0f;
        pendingHighSurrogate = 0;
    }

    /**
     * Returns the caret boundary nearest to a local horizontal click offset.
     * Prefix widths are measured monotonically by the caller's font probe.
     */
    static int caretIndexAt(String text, float localX, ToDoubleFunction<String> measurePrefix) {
        String value = text == null ? "" : text;
        if (value.isEmpty() || localX <= 0.0f) return 0;
        if (!Float.isFinite(localX)) return 0;
        if (measurePrefix == null) return value.length();
        double fullWidth = measurePrefix.applyAsDouble(value);
        if (localX >= fullWidth) return value.length();
        int lo = 0;
        int hi = value.codePointCount(0, value.length());
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            int end = value.offsetByCodePoints(0, mid);
            if (measurePrefix.applyAsDouble(value.substring(0, end)) <= localX) lo = mid;
            else hi = mid - 1;
        }
        int before = value.offsetByCodePoints(0, lo);
        if (before == value.length()) return before;
        int after = value.offsetByCodePoints(before, 1);
        double left = measurePrefix.applyAsDouble(value.substring(0, before));
        double right = measurePrefix.applyAsDouble(value.substring(0, after));
        return Math.abs(right - localX) < Math.abs(localX - left) ? after : before;
    }
}
