/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.text;

import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;

import combatant.client.input.InputKey;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.input.InputModifiers;
import combatant.client.input.event.TextCompositionEvent;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.CombatantTextInputTarget;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.ScissorFunction;

import java.util.Arrays;

//TODO: Reuse the existing text editing model as the foundation of shared text field behavior. Separate text operations and editing constraints from screen-specific geometry, rendering and focus handling.
/** Shared single-line editing, selection and horizontal viewport for custom GUI fields. */
public final class SingleLineTextInput implements CombatantTextInputTarget {
    private static SingleLineTextInput mouseCapture;
    private final int limit;
    private final java.util.function.IntPredicate allowed;
    private String value = "";
    private int cursor;
    private int anchor;
    private boolean leadingAffinity;
    private float offset;
    private float viewX;
    private float viewW;
    private float fontSize;
    private TextRenderer font;
    private RuntimeTextLayout.CaretLayout caretLayout;
    private String laidOutText;
    private long lastClickMs;
    private int lastClickIndex = -1;
    private String composition = "";
    private int compositionCaret;

    public SingleLineTextInput(int limit) {
        this(limit, ch -> !Character.isISOControl(ch));
    }

    public SingleLineTextInput(int limit, java.util.function.IntPredicate allowed) {
        this.limit = Math.max(1, limit);
        this.allowed = allowed != null ? allowed : ch -> !Character.isISOControl(ch);
    }

    public String text() { return value; }
    public int cursor() { return cursor; }
    public int selectionStart() { return Math.min(anchor, cursor); }
    public int selectionEnd() { return Math.max(anchor, cursor); }
    public boolean hasSelection() { return anchor != cursor; }
    /** Current horizontal text viewport displacement, in layout pixels. */
    public float viewportOffset() { return offset; }
    /** Current IME preedit string; it is not part of the committed text. */
    public String compositionText() { return composition; }
    public int compositionCaret() { return compositionCaret; }

    public void setText(String next) {
        leadingAffinity = false;
        value = filter(normalize(next));
        if (value.length() > limit) value = value.substring(0, RuntimeTextLayout.safeUtf16End(value, limit));
        cursor = RuntimeTextLayout.safeUtf16End(value, cursor);
        anchor = RuntimeTextLayout.safeUtf16End(value, anchor);
        offset = 0f;
    }

    public void clear() { setText(""); cursor = anchor = 0; }
    public void moveToEnd() { cursor = anchor = value.length(); leadingAffinity = false; }
    public void unfocus() {
        if (mouseCapture == this) mouseCapture = null;
        composition = "";
        CombatantTextInputBridge.blur(this);
    }

    private static String normalize(String s) {
        return s == null ? "" : s.replace('\r', ' ').replace('\n', ' ');
    }

    private String filter(String s) {
        StringBuilder result = new StringBuilder(s.length());
        s.codePoints().filter(allowed).forEach(result::appendCodePoint);
        return result.toString();
    }

    public void type(char c) {
        if (allowed.test(c)) insert(String.valueOf(c));
    }

    public void insert(String text) {
        composition = "";
        String normalized = filter(normalize(text));
        if (normalized.isEmpty()) return;
        int from = selectionStart(), to = selectionEnd();
        int available = Math.max(0, limit - (value.length() - (to - from)));
        if (available == 0) return;
        if (normalized.length() > available) {
            normalized = normalized.substring(0, RuntimeTextLayout.safeUtf16End(normalized, available));
        }
        if (normalized.isEmpty()) return;
        value = value.substring(0, from) + normalized + value.substring(to);
        cursor = anchor = RuntimeTextLayout.ceilClusterEnd(value, from + normalized.length());
        leadingAffinity = false;
    }

    @Override
    public boolean insertText(String text) {
        insert(text);
        return true;
    }

    @Override
    public void updateComposition(TextCompositionEvent event) {
        composition = filter(normalize(event.text()));
        compositionCaret = RuntimeTextLayout.safeUtf16End(composition, event.caretPosition());
    }

    public void backspace() {
        if (eraseSelection()) return;
        if (cursor == 0) return;
        int from = RuntimeTextLayout.previousClusterStart(value, cursor);
        value = value.substring(0, from) + value.substring(cursor);
        cursor = anchor = RuntimeTextLayout.safeUtf16End(value, from);
        leadingAffinity = false;
    }

    public void delete() {
        if (eraseSelection()) return;
        if (cursor >= value.length()) return;
        int to = RuntimeTextLayout.nextClusterEnd(value, cursor);
        value = value.substring(0, cursor) + value.substring(to);
        cursor = anchor = RuntimeTextLayout.safeUtf16End(value, cursor);
        leadingAffinity = false;
    }

    private boolean eraseSelection() {
        if (!hasSelection()) return false;
        int from = selectionStart(), to = selectionEnd();
        value = value.substring(0, from) + value.substring(to);
        cursor = anchor = RuntimeTextLayout.safeUtf16End(value, from);
        leadingAffinity = false;
        return true;
    }

    public void selectAll() { anchor = 0; cursor = value.length(); leadingAffinity = false; }
    public void copy() { if (hasSelection()) ClipboardUtil.copy(value.substring(selectionStart(), selectionEnd())); }
    public void cut() { if (hasSelection()) { copy(); eraseSelection(); } }

    public void move(int pos, boolean extend) {
        cursor = RuntimeTextLayout.safeUtf16End(value, pos);
        leadingAffinity = false;
        if (!extend) anchor = cursor;
    }

    private int wordBoundary(int pos, int direction) {
        int[] ends = RuntimeTextLayout.clusterEnds(value);
        int boundary = RuntimeTextLayout.safeUtf16End(value, pos);
        int i = boundary == 0 ? 0 : Arrays.binarySearch(ends, boundary) + 1;
        if (direction < 0) {
            while (i > 0 && Character.isWhitespace(clusterCodePoint(ends, i - 1))) i--;
            if (i > 0) {
                boolean word = wordCharacter(clusterCodePoint(ends, i - 1));
                while (i > 0) {
                    int cp = clusterCodePoint(ends, i - 1);
                    if (Character.isWhitespace(cp) || wordCharacter(cp) != word) break;
                    i--;
                }
            }
        } else {
            if (i < ends.length) {
                boolean word = wordCharacter(clusterCodePoint(ends, i));
                while (i < ends.length) {
                    int cp = clusterCodePoint(ends, i);
                    if (Character.isWhitespace(cp) || wordCharacter(cp) != word) break;
                    i++;
                }
            }
            while (i < ends.length && Character.isWhitespace(clusterCodePoint(ends, i))) i++;
        }
        return i == 0 ? 0 : ends[i - 1];
    }

    private int clusterCodePoint(int[] ends, int index) {
        return value.codePointAt(index == 0 ? 0 : ends[index - 1]);
    }

    private static boolean wordCharacter(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_';
    }

    /** Returns true for keys owned by a focused text field (including unrecognized shortcuts). */
    public boolean keyPressed(InputKey inputKey, InputModifiers modifiers) {
        return keyPressed(inputKey.physicalKey(), inputKey.shortcutKey(), modifiers.mask());
    }

    public boolean keyPressed(int key, int shortcutKey, int modifiers) {
        boolean shortcut = InputModifierMask.has(modifiers, InputModifierMask.SHORTCUT);
        boolean shift = InputModifierMask.has(modifiers, InputModifierMask.SHIFT);
        if (shortcut) {
            switch (shortcutKey) {
                case 'a' -> selectAll();
                case 'c' -> copy();
                case 'x' -> cut();
                case 'v' -> insert(ClipboardUtil.get());
                case InputKeys.LEFT -> move(wordBoundary(cursor, -1), shift);
                case InputKeys.RIGHT -> move(wordBoundary(cursor, 1), shift);
                case InputKeys.BACKSPACE -> { if (!hasSelection()) move(wordBoundary(cursor, -1), true); eraseSelection(); }
                case InputKeys.DELETE -> { if (!hasSelection()) move(wordBoundary(cursor, 1), true); eraseSelection(); }
                case InputKeys.HOME -> move(0, shift);
                case InputKeys.END -> move(value.length(), shift);
            }
            return true;
        }
        switch (key) {
            case InputKeys.BACKSPACE -> backspace();
            case InputKeys.DELETE -> delete();
            case InputKeys.LEFT -> move(!shift && hasSelection() ? selectionStart() : RuntimeTextLayout.previousClusterStart(value, cursor), shift);
            case InputKeys.RIGHT -> move(!shift && hasSelection() ? selectionEnd() : RuntimeTextLayout.nextClusterEnd(value, cursor), shift);
            case InputKeys.HOME -> move(0, shift);
            case InputKeys.END -> move(value.length(), shift);
            default -> { return false; }
        }
        return true;
    }

    public void beginDrag(float mouseX, boolean shift) {
        if (font == null) return;
        int hit = hit(mouseX);
        long now = System.currentTimeMillis();
        boolean doubleClick = !shift && lastClickIndex == hit && now - lastClickMs <= 350;
        if (doubleClick) {
            anchor = wordBoundary(hit, -1);
            cursor = wordBoundary(hit, 1);
            leadingAffinity = false;
        } else {
            if (!shift) anchor = hit;
            cursor = hit;
        }
        lastClickMs = now;
        lastClickIndex = hit;
        mouseCapture = this;
    }

    public static void mouseMoved(float mouseX) {
        if (mouseCapture != null) mouseCapture.cursor = mouseCapture.hit(mouseX);
    }

    public static void mouseReleased() { mouseCapture = null; }

    public void layout(float x, float width, TextRenderer textFont, float size) {
        layout(x, width, textFont, size, false);
    }

    public void layout(float x, float width, TextRenderer textFont, float size, boolean mask) {
        masked = mask;
        viewX = x;
        viewW = Math.max(1f, width);
        font = textFont;
        fontSize = size;
        refreshCarets();
        keepCursorVisible();
    }

    private boolean masked;
    private String displayed() { return masked ? "*".repeat(value.length()) : value; }
    private void refreshCarets() {
        laidOutText = displayed();
        caretLayout = RuntimeTextLayout.carets(font, laidOutText,
                LayoutRender2D.scaleForSize(fontSize));
    }

    private void ensureCarets() {
        if (caretLayout == null || !displayed().equals(laidOutText)) refreshCarets();
    }

    private float pos(int index) {
        return caretLayout.position(Math.max(0, Math.min(index, value.length())));
    }

    private int hit(float mouseX) {
        if (font == null) return cursor;
        ensureCarets();
        float px = mouseX - viewX + offset;
        var hit = caretLayout.hit(px);
        int floor = RuntimeTextLayout.safeUtf16End(value, hit.offset());
        if (floor == hit.offset()) {
            leadingAffinity = hit.leadingAffinity();
            return floor;
        }
        int ceil = RuntimeTextLayout.ceilClusterEnd(value, hit.offset());
        leadingAffinity = false;
        return Math.abs(px - pos(floor)) <= Math.abs(px - pos(ceil)) ? floor : ceil;
    }

    private void keepCursorVisible() {
        if (font == null) return;
        float x = caretLayout.position(cursor, leadingAffinity);
        if (x - offset < 0) offset = x;
        float caretWidth = GuiTextCaret.width(fontSize);
        if (x - offset > viewW - caretWidth) offset = x - viewW + caretWidth;
        offset = Math.max(0f, Math.min(offset, Math.max(0f, caretLayout.width() + caretWidth - viewW)));
    }

    /** Uses {@code y} as the text baseline; rendering remains clipped to the supplied viewport. */
    public void render(float x, float y, float w, float h, TextRenderer textFont, float size,
                       int color, int selectionColor, boolean focused) {
        render(x, y, w, h, textFont, size, color, selectionColor, focused, false);
    }

    public void render(float x, float y, float w, float h, TextRenderer textFont, float size,
                       int color, int selectionColor, boolean focused, boolean mask) {
        layout(x, w, textFont, size, mask);
        if (focused) {
            CombatantTextInputBridge.focus(this, Math.round(x), Math.round(y - h * 0.35f),
                    Math.round(x + w), Math.round(y + h * 1.35f));
        } else {
            CombatantTextInputBridge.blur(this);
        }
        float drawX = x - offset;
        boolean clipped = ScissorFunction.pushRaw(x, y - h * 0.35f, Math.max(1f, w), Math.max(1f, h * 1.7f));
        if (focused && hasSelection()) {
            caretLayout.selection(selectionStart(), selectionEnd(), (left, right) ->
                    LayoutRender2D.drawRect(drawX + left, y - h * 0.12f, right - left, h * 0.95f, selectionColor));
        }
        LayoutRender2D.drawText(textFont, laidOutText, drawX, y, size, color, false);
        float caretX = drawX + caretLayout.position(cursor, leadingAffinity);
        if (focused && !composition.isEmpty()) {
            String visibleComposition = mask ? "*".repeat(composition.length()) : composition;
            LayoutRender2D.drawText(textFont, visibleComposition, caretX, y, size, color, false);
            RuntimeTextLayout.CaretLayout preedit = RuntimeTextLayout.carets(textFont, visibleComposition,
                    LayoutRender2D.scaleForSize(size));
            LayoutRender2D.drawRect(caretX, y + h * 0.88f, Math.max(1f, preedit.width()), 1f, color);
            GuiTextCaret.draw(caretX + preedit.position(compositionCaret), y, textFont, size, color);
        } else if (focused && (System.currentTimeMillis() / 500L) % 2 == 0) {
            GuiTextCaret.draw(caretX, y, textFont, size, color);
        }
        if (clipped) ScissorFunction.pop();
    }
}
