/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.util.text;

import combatant.client.render.engine.text.RuntimeTextLayout;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.IntPredicate;

/**
 * Mutable owner-local single-line draft. Offsets are UTF-16 grapheme boundaries;
 * selection direction is retained as anchor and caret. The caller owns model acceptance,
 * clipboard, composition, geometry and lifetime. Instances must not be shared across owners
 * or published as application data.
 */
public final class TextEditBuffer {
    private final int limit;
    private final IntPredicate allowed;
    private final History history;
    private String value = "";
    // Lazily built only for word selection; invalidated on every text replacement.
    private int[] wordSelectionEnds;
    private WordRange wordSelectionRange;
    private int cursor;
    private int anchor;

    public TextEditBuffer(int limit) {
        this(limit, null);
    }

    /** The limit counts UTF-16 units; the predicate receives complete Unicode code points. */
    public TextEditBuffer(int limit, IntPredicate allowed) {
        this(limit, allowed, 0, 0);
    }

    /**
     * Enables local undo/redo only when both history limits are positive. The UTF-16 budget
     * counts both text snapshots of every retained edit, even when strings share storage.
     * Use zero limits for sensitive fields; history may retain previous draft values.
     */
    public TextEditBuffer(int limit, IntPredicate allowed, int maxHistoryEntries, int maxHistoryUtf16Units) {
        if (maxHistoryEntries < 0 || maxHistoryUtf16Units < 0
                || (maxHistoryEntries == 0) != (maxHistoryUtf16Units == 0)) {
            throw new IllegalArgumentException("History limits must both be positive or both be zero");
        }
        this.limit = Math.max(1, limit);
        this.allowed = allowed != null ? allowed : ch -> !Character.isISOControl(ch);
        history = maxHistoryEntries == 0 ? null : new History(maxHistoryEntries, maxHistoryUtf16Units);
    }

    public String text() { return value; }
    public int caret() { return cursor; }
    public int anchor() { return anchor; }
    public int selectionStart() { return Math.min(anchor, cursor); }
    public int selectionEnd() { return Math.max(anchor, cursor); }
    public boolean hasSelection() { return anchor != cursor; }
    public String selectedText() { return value.substring(selectionStart(), selectionEnd()); }

    public boolean accepts(int codePoint) {
        return Character.isValidCodePoint(codePoint)
                && (codePoint < Character.MIN_SURROGATE || codePoint > Character.MAX_SURROGATE)
                && allowed.test(codePoint);
    }

    /** Normalizes line breaks and filters code points without changing the draft or selection. */
    public String filterInput(String text) {
        if (text == null || text.isEmpty()) return "";
        var result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\r' || cp == '\n') cp = ' ';
            if (accepts(cp)) result.appendCodePoint(cp);
        }
        return result.toString();
    }

    /** Replaces the draft, clamps selection endpoints and discards all local history.
     * An authoritative replacement is a history boundary even if the normalized text is equal.
     */
    public void setText(String text) {
        String next = filterInput(text);
        if (next.length() > limit) next = next.substring(0, RuntimeTextLayout.safeUtf16End(next, limit));
        value = next;
        wordSelectionEnds = null;
        wordSelectionRange = null;
        select(anchor, cursor);
        discardHistory();
    }

    public void select(int anchor, int caret) {
        this.anchor = RuntimeTextLayout.safeUtf16End(value, anchor);
        cursor = RuntimeTextLayout.safeUtf16End(value, caret);
    }

    public void selectAll() { anchor = 0; cursor = value.length(); }

    public void move(int position, boolean extend) {
        cursor = RuntimeTextLayout.safeUtf16End(value, position);
        if (!extend) anchor = cursor;
    }

    public int previousCaret() { return RuntimeTextLayout.previousClusterStart(value, cursor); }
    public int nextCaret() { return RuntimeTextLayout.nextClusterEnd(value, cursor); }

    /**
     * Replaces the selection with the admitted grapheme prefix. Returns false when no input
     * fits or survives filtering; in that case the selection and text remain unchanged.
     * The caret is normalized again after concatenation because adjacent clusters can merge.
     */
    public boolean insert(String text) {
        String next = filterInput(text);
        if (next.isEmpty()) return false;
        int from = selectionStart(), to = selectionEnd();
        int available = limit - (value.length() - (to - from));
        if (available == 0) return false;
        if (next.length() > available) next = next.substring(0, RuntimeTextLayout.safeUtf16End(next, available));
        if (next.isEmpty()) return false;
        String before = value;
        int beforeAnchor = anchor, beforeCaret = cursor;
        value = value.substring(0, from) + next + value.substring(to);
        wordSelectionEnds = null;
        wordSelectionRange = null;
        cursor = anchor = RuntimeTextLayout.ceilClusterEnd(value, from + next.length());
        recordEdit(before, beforeAnchor, beforeCaret);
        return true;
    }

    public boolean backspace() {
        if (eraseSelection()) return true;
        if (cursor == 0) return false;
        return erase(previousCaret(), cursor);
    }

    public boolean delete() {
        if (eraseSelection()) return true;
        if (cursor == value.length()) return false;
        return erase(cursor, nextCaret());
    }

    public boolean eraseSelection() {
        return hasSelection() && erase(selectionStart(), selectionEnd());
    }

    /** Deletes the selection or one logical word run, retaining the original caret for undo. */
    public boolean deleteWord(int direction) {
        if (direction != -1 && direction != 1) throw new IllegalArgumentException("Expected direction -1 or 1");
        if (eraseSelection()) return true;
        int end = wordBoundary(cursor, direction);
        return end != cursor && erase(Math.min(cursor, end), Math.max(cursor, end));
    }

    private boolean erase(int from, int to) {
        String before = value;
        int beforeAnchor = anchor, beforeCaret = cursor;
        value = value.substring(0, from) + value.substring(to);
        wordSelectionEnds = null;
        wordSelectionRange = null;
        cursor = anchor = RuntimeTextLayout.safeUtf16End(value, from);
        recordEdit(before, beforeAnchor, beforeCaret);
        return true;
    }

    public boolean canUndo() { return history != null && !history.undo.isEmpty(); }
    public boolean canRedo() { return history != null && !history.redo.isEmpty(); }

    /** Restores the exact pre-edit text and directed selection, without reapplying input filters. */
    public boolean undo() {
        if (!canUndo()) return false;
        var edit = history.undo.removeLast();
        history.redo.addLast(edit);
        restore(edit.before());
        return true;
    }

    /** Restores the text and selection recorded immediately after the undone edit. */
    public boolean redo() {
        if (!canRedo()) return false;
        var edit = history.redo.removeLast();
        history.undo.addLast(edit);
        restore(edit.after());
        return true;
    }

    /** Clears retained draft snapshots on owner retirement or policy/authority replacement. */
    public void discardHistory() {
        if (history != null) history.clear();
    }

    private void restore(Snapshot state) {
        value = state.text();
        wordSelectionEnds = null;
        wordSelectionRange = null;
        anchor = state.anchor();
        cursor = state.caret();
    }

    private void recordEdit(String before, int beforeAnchor, int beforeCaret) {
        if (history == null || before.equals(value)) return;
        long units = (long) before.length() + value.length();
        history.record(before, beforeAnchor, beforeCaret, value, anchor, cursor, units);
    }

    private record Snapshot(String text, int anchor, int caret) {
        @Override public String toString() { return "TextEditBuffer.Snapshot"; }
    }

    private record Edit(Snapshot before, Snapshot after, long units) {
        @Override public String toString() { return "TextEditBuffer.Edit"; }
    }

    private static final class History {
        private final int maxEntries, maxUnits;
        private final ArrayDeque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
        private long units;

        private History(int maxEntries, int maxUnits) {
            this.maxEntries = maxEntries;
            this.maxUnits = maxUnits;
        }

        private void record(String before, int beforeAnchor, int beforeCaret,
                String after, int afterAnchor, int afterCaret, long cost) {
            // An unrecordable mutation is a barrier: earlier snapshots cannot undo across it.
            if (cost > maxUnits) {
                clear();
                return;
            }
            while (!redo.isEmpty()) units -= redo.removeLast().units();
            while (undo.size() >= maxEntries || units + cost > maxUnits) {
                units -= undo.removeFirst().units();
            }
            undo.addLast(new Edit(new Snapshot(before, beforeAnchor, beforeCaret),
                    new Snapshot(after, afterAnchor, afterCaret), cost));
            units += cost;
        }

        private void clear() {
            undo.clear();
            redo.clear();
            units = 0;
        }
    }

    /** Logical range of one run, using the same lexical classes as word navigation. */
    public record WordRange(int start, int end) { }

    /** Hit affinity disambiguates adjacent graphemes at the same logical boundary.
     * Whitespace selects its own run, rather than silently including the next word. */
    public WordRange wordRangeAt(int offset, boolean leadingAffinity) {
        if (value.isEmpty()) return new WordRange(0, 0);
        if (wordSelectionEnds == null) wordSelectionEnds = RuntimeTextLayout.clusterEnds(value);
        int[] ends = wordSelectionEnds;
        int boundary = Math.clamp(offset, 0, value.length());
        int found = Arrays.binarySearch(ends, boundary);
        int index = found < 0 ? -found - 1 : found + (leadingAffinity ? 1 : 0);
        index = Math.clamp(index, 0, ends.length - 1);
        var cached = wordSelectionRange;
        if (cached != null && ends[index] > cached.start() && ends[index] <= cached.end()) return cached;
        int kind = wordClass(clusterCodePoint(ends, index));
        int first = index, last = index;
        while (first > 0 && wordClass(clusterCodePoint(ends, first - 1)) == kind) first--;
        while (last + 1 < ends.length && wordClass(clusterCodePoint(ends, last + 1)) == kind) last++;
        return wordSelectionRange = new WordRange(first == 0 ? 0 : ends[first - 1], ends[last]);
    }

    /** Keeps the original word selected when reversing direction during a word drag. */
    public void selectWordRange(WordRange seed, WordRange hit) {
        if (hit.end() <= seed.start() && hit.start() < seed.start()) select(seed.end(), hit.start());
        else if (hit.start() >= seed.end() && hit.end() > seed.end()) select(seed.start(), hit.end());
        else select(seed.start(), seed.end());
    }

    private static int wordClass(int codePoint) {
        return Character.isWhitespace(codePoint) ? 0 : wordCharacter(codePoint) ? 1 : 2;
    }

    /** Logical word navigation: direction is -1 or 1; punctuation and whitespace delimit runs. */
    public int wordBoundary(int pos, int direction) {
        if (direction != -1 && direction != 1) throw new IllegalArgumentException("Expected direction -1 or 1");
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

}
