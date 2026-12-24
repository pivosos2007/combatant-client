/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.event.TextCompositionEvent;

import java.util.List;

/**
 * Transient platform preedit for a single native text lease. Caret offsets are UTF-16
 * boundaries; block order follows the platform event. Consumers must read the current
 * lease on the owner thread and must not persist, trace or publish preedit as model data.
 */
public final class UiTextComposition {
    public static final UiTextComposition EMPTY = new UiTextComposition("", 0, List.of(), -1);
    private static final int MAX_BLOCKS = 1024;
    private static final int MAX_UNITS = UiControlEvent.Text.MAX_UTF16_UNITS;

    private final String text;
    private final int caret;
    private final List<String> blocks;
    private final int focusedBlock;

    private UiTextComposition(String text, int caret, List<String> blocks, int focusedBlock) {
        this.text = text;
        this.caret = caret;
        this.blocks = blocks;
        this.focusedBlock = focusedBlock;
    }

    public String text() { return text; }
    public int caret() { return caret; }
    public List<String> blocks() { return blocks; }
    public int focusedBlock() { return focusedBlock; }
    public boolean active() { return !text.isEmpty(); }

    boolean sameContent(UiTextComposition other) {
        return this == other || caret == other.caret && focusedBlock == other.focusedBlock
                && text.equals(other.text) && blocks.equals(other.blocks);
    }

    /** Invalid or oversized preedit clears the previous snapshot rather than retaining stale text. */
    static UiTextComposition from(TextCompositionEvent event) {
        if (event == null) return EMPTY;
        String text = event.text();
        var blocks = event.blocks();
        if (text.isEmpty() || text.length() > MAX_UNITS || blocks.size() > MAX_BLOCKS
                || !wellFormed(text)) return EMPTY;
        int remaining = MAX_UNITS;
        for (String block : blocks) {
            if (block.length() > remaining || !wellFormed(block)) return EMPTY;
            remaining -= block.length();
        }
        int caret = Math.clamp(event.caretPosition(), 0, text.length());
        if (caret > 0 && caret < text.length() && Character.isLowSurrogate(text.charAt(caret))) caret--;
        int focused = event.focusedBlock();
        if (focused < 0 || focused >= blocks.size()) focused = -1;
        return new UiTextComposition(text, caret, List.copyOf(blocks), focused);
    }

    private static boolean wellFormed(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (++i == value.length() || !Character.isLowSurrogate(value.charAt(i))) return false;
            } else if (Character.isLowSurrogate(ch)) return false;
        }
        return true;
    }
}
