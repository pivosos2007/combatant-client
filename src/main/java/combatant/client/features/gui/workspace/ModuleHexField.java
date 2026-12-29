/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.workspace;

import combatant.client.features.gui.domain.setting.ColorSetting;
import combatant.client.input.InputModifierMask;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.SingleLineTextInput;

import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

final class ModuleHexField {
    private static final float SIZE = 5.4f;
    private static final HexFormat HEX = HexFormat.of().withUpperCase();
    private final SingleLineTextInput input = new SingleLineTextInput(8, HexFormat::isHexDigit);
    private boolean invalid;
    private float scale = 1f;
    private float prefix;
    private String lastRejected = "";

    static float labelWidth() {
        return LayoutRender2D.textWidth(BuiltinFontCatalog.ONEST_MEDIUM.renderer(), "HEX", SIZE);
    }

    void begin(ColorSetting color) {
        String literal = HEX.toHexDigits(color.argb());
        input.setText(color.alphaAllowed() ? literal : literal.substring(2));
        input.selectAll();
        invalid = false;
        lastRejected = "";
        layout(0, 1);
    }

    private void layout(float x, float scale) {
        this.scale = scale > 0 ? scale : 1f;
        var font = BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        prefix = LayoutRender2D.textWidth(font, "#", SIZE * this.scale);
        input.layout(x + (16 + labelWidth()) * this.scale + prefix, 40 * this.scale, font, SIZE * this.scale);
    }

    void press(float left, float height, float mouseX) {
        if (height <= 0) return;
        layout(left, height / 12);
        input.beginDrag(mouseX, false);
    }

    void mouseMoved(float mouseX) {
        SingleLineTextInput.mouseMoved(mouseX);
    }

    void describe(Map<String, Object> row) {
        row.put("inputValue", input.text());
        row.put("hexError", invalid);
        row.put("selectionStart", (prefix + input.characterOffset(input.selectionStart())) / scale);
        row.put("selectionEnd", (prefix + input.characterOffset(input.selectionEnd())) / scale);
        row.put("caret", (prefix + input.caretOffset()) / scale + 0.3f);
    }

    float caretBase() {
        return (prefix + input.characterOffset(input.cursor())) / scale;
    }

    String text() {
        return input.text();
    }

    String takeRejected() {
        String rejected = lastRejected;
        lastRejected = "";
        return rejected;
    }

    void unfocus() {
        input.unfocus();
    }

    void insert(String value) {
        String source = value == null ? "" : value.strip().replaceFirst("^(?:#|0[xX])", "");
        StringBuilder accepted = new StringBuilder();
        StringBuilder rejected = new StringBuilder();
        for (int i = 0; i < source.length(); ) {
            int cp = source.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= '0' && cp <= '9' || cp >= 'a' && cp <= 'f' || cp >= 'A' && cp <= 'F') {
                accepted.appendCodePoint(cp);
            } else if (!Character.isWhitespace(cp)) {
                if (rejected.length() == 0) rejected.appendCodePoint(cp);
            }
        }
        if (accepted.length() > 0) invalid = false;
        input.insert(accepted.toString().toUpperCase(Locale.ROOT));
        lastRejected = rejected.toString();
    }

    void key(int key, int shortcut, int modifiers) {
        lastRejected = "";
        if (InputModifierMask.has(modifiers, InputModifierMask.SHORTCUT)) {
            if (shortcut == 'v') {
                insert(ClipboardUtil.get());
                return;
            }
            if (shortcut == 'c' || shortcut == 'x') {
                if (invalid) invalid = false;
                String text = input.text();
                ClipboardUtil.copy("#" + (input.hasSelection()
                        ? text.substring(input.selectionStart(), input.selectionEnd()) : text));
                if (shortcut == 'x' && input.hasSelection()) input.delete();
                return;
            }
        }
        invalid = false;
        input.keyPressed(key, shortcut, modifiers);
    }

    Integer parse(boolean alphaAllowed) {
        String text = input.text();
        if (text.length() == 3) {
            int rgb = HexFormat.fromHexDigits(text);
            return 0xff000000 | (rgb >> 8) * 0x110000 | ((rgb >> 4) & 15) * 0x1100 | (rgb & 15) * 0x11;
        }
        if (text.length() == 6 || text.length() == 8) {
            int argb = HexFormat.fromHexDigits(text);
            return !alphaAllowed || text.length() == 6 ? argb | 0xff000000 : argb;
        }
        invalid = true;
        return null;
    }
}
