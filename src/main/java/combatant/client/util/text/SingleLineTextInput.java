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

/** Shared single-line editing, selection and horizontal viewport for custom GUI fields. */
public final class SingleLineTextInput implements CombatantTextInputTarget {
    private static SingleLineTextInput mouseCapture;
    private final TextEditBuffer buffer;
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
        buffer = new TextEditBuffer(limit, allowed);
    }

    public String text() { return buffer.text(); }
    public int cursor() { return buffer.caret(); }
    public int selectionStart() { return buffer.selectionStart(); }
    public int selectionEnd() { return buffer.selectionEnd(); }
    public boolean hasSelection() { return buffer.hasSelection(); }
    /** Current horizontal text viewport displacement, in layout pixels. */
    public float viewportOffset() { return offset; }
    /** Current IME preedit string; it is not part of the committed text. */
    public String compositionText() { return composition; }
    public int compositionCaret() { return compositionCaret; }

    public void setText(String next) {
        leadingAffinity = false;
        buffer.setText(next);
        offset = 0f;
    }

    public void clear() { setText(""); }
    public void moveToEnd() { move(text().length(), false); }
    public void unfocus() {
        if (mouseCapture == this) mouseCapture = null;
        composition = "";
        CombatantTextInputBridge.blur(this);
    }

    public void type(char c) {
        if (buffer.accepts(c)) insert(String.valueOf(c));
    }

    public void insert(String text) {
        composition = "";
        if (buffer.insert(text)) leadingAffinity = false;
    }

    @Override
    public boolean insertText(String text) {
        insert(text);
        return true;
    }

    @Override
    public void updateComposition(TextCompositionEvent event) {
        composition = buffer.filterInput(event.text());
        compositionCaret = RuntimeTextLayout.safeUtf16End(composition, event.caretPosition());
    }

    public void backspace() {
        if (buffer.backspace()) leadingAffinity = false;
    }

    public void delete() {
        if (buffer.delete()) leadingAffinity = false;
    }

    private boolean eraseSelection() {
        if (!buffer.eraseSelection()) return false;
        leadingAffinity = false;
        return true;
    }

    public void selectAll() { buffer.selectAll(); leadingAffinity = false; }
    public void copy() { if (hasSelection()) ClipboardUtil.copy(buffer.selectedText()); }
    public void cut() { if (hasSelection()) { copy(); eraseSelection(); } }

    public void move(int pos, boolean extend) {
        buffer.move(pos, extend);
        leadingAffinity = false;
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
                case InputKeys.LEFT -> move(buffer.wordBoundary(cursor(), -1), shift);
                case InputKeys.RIGHT -> move(buffer.wordBoundary(cursor(), 1), shift);
                case InputKeys.BACKSPACE -> { if (buffer.deleteWord(-1)) leadingAffinity = false; }
                case InputKeys.DELETE -> { if (buffer.deleteWord(1)) leadingAffinity = false; }
                case InputKeys.HOME -> move(0, shift);
                case InputKeys.END -> move(text().length(), shift);
            }
            return true;
        }
        switch (key) {
            case InputKeys.BACKSPACE -> backspace();
            case InputKeys.DELETE -> delete();
            case InputKeys.LEFT -> move(!shift && hasSelection() ? selectionStart() : buffer.previousCaret(), shift);
            case InputKeys.RIGHT -> move(!shift && hasSelection() ? selectionEnd() : buffer.nextCaret(), shift);
            case InputKeys.HOME -> move(0, shift);
            case InputKeys.END -> move(text().length(), shift);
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
            buffer.select(buffer.wordBoundary(hit, -1), buffer.wordBoundary(hit, 1));
            leadingAffinity = false;
        } else {
            buffer.move(hit, shift);
        }
        lastClickMs = now;
        lastClickIndex = hit;
        mouseCapture = this;
    }

    public static void mouseMoved(float mouseX) {
        if (mouseCapture != null) mouseCapture.buffer.move(mouseCapture.hit(mouseX), true);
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
    private String displayed() { return masked ? "*".repeat(text().length()) : text(); }
    private void refreshCarets() {
        laidOutText = displayed();
        caretLayout = RuntimeTextLayout.carets(font, laidOutText,
                LayoutRender2D.scaleForSize(fontSize));
    }

    private void ensureCarets() {
        if (caretLayout == null || !displayed().equals(laidOutText)) refreshCarets();
    }

    public float caretOffset() {
        ensureCarets();
        return caretLayout.position(cursor(), leadingAffinity);
    }

    public float characterOffset(int index) {
        ensureCarets();
        return pos(index);
    }

    private float pos(int index) {
        return caretLayout.position(Math.max(0, Math.min(index, text().length())));
    }

    private int hit(float mouseX) {
        if (font == null) return cursor();
        ensureCarets();
        float px = mouseX - viewX + offset;
        var hit = caretLayout.hit(px);
        int floor = RuntimeTextLayout.safeUtf16End(text(), hit.offset());
        if (floor == hit.offset()) {
            leadingAffinity = hit.leadingAffinity();
            return floor;
        }
        int ceil = RuntimeTextLayout.ceilClusterEnd(text(), hit.offset());
        leadingAffinity = false;
        return Math.abs(px - pos(floor)) <= Math.abs(px - pos(ceil)) ? floor : ceil;
    }

    private void keepCursorVisible() {
        if (font == null) return;
        float x = caretLayout.position(cursor(), leadingAffinity);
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
        float caretX = drawX + caretLayout.position(cursor(), leadingAffinity);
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
