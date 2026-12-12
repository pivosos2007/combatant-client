/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.text.RuntimeTextLayout;

import java.util.Objects;

/**
 * Borrowed single-line editor geometry, in logical viewport pixels. The presenter shapes
 * exactly the supplied TextRun using its active text backend, then returns that CaretLayout
 * to the host. Neither this class nor the editor performs a second shaping pass.
 * Do not retain text runs or geometry across leases or publish them to script workers.
 */
public final class UiTextEditorGeometry {
    /** Text to render and shape, including transient replacement of the selection by preedit. */
    public static final class TextRun {
        private final String draft, preedit, text;
        private final int start, end;

        private TextRun(UiTextEditorPresentation presentation) {
            var value = presentation.draft();
            draft = value.text();
            preedit = presentation.composition().text();
            start = preedit.isEmpty() ? -1 : Math.min(value.anchor(), value.caret());
            end = preedit.isEmpty() ? -1 : Math.max(value.anchor(), value.caret());
            text = start < 0 ? draft : draft.substring(0, start) + preedit + draft.substring(end);
        }

        public String text() { return text; }
        public boolean composing() { return start >= 0; }
        public int compositionStart() { return start; }
        public int compositionEnd() { return start < 0 ? -1 : start + preedit.length(); }

        private boolean matches(UiTextEditorPresentation presentation) {
            var value = presentation.draft();
            if (value == null || value.text() != draft || !preedit.equals(presentation.composition().text())) return false;
            return !composing() || start == Math.min(value.anchor(), value.caret())
                    && end == Math.max(value.anchor(), value.caret());
        }
    }

    private final TextRun run;
    private final UiTextEditorPresentation presentation;
    private final RuntimeTextLayout.CaretLayout carets;
    private final float width, caretWidth, offset, caretX;
    private final boolean affinity;

    private UiTextEditorGeometry(TextRun run, UiTextEditorPresentation presentation,
            RuntimeTextLayout.CaretLayout carets, float width, float caretWidth, float previousOffset,
            boolean affinity, boolean dragging) {
        this.run = run;
        this.presentation = presentation;
        this.carets = carets;
        this.width = width;
        this.caretWidth = caretWidth;
        this.affinity = affinity;
        int caret = run.composing() ? run.start + presentation.composition().caret() : presentation.draft().caret();
        // Preedit can merge with adjacent graphemes. The renderer and hit testing must agree
        // on a valid boundary of the combined shaped text, not an arbitrary UTF-16 unit.
        caret = RuntimeTextLayout.safeUtf16End(run.text, caret);
        float x = carets.position(caret, !run.composing() && affinity);
        if (!Float.isFinite(x)) throw new IllegalArgumentException("Invalid text caret geometry");
        offset = dragging ? clampOffset(previousOffset, carets.width(), width, caretWidth)
                : keepVisible(previousOffset, x, carets.width(), width, caretWidth);
        caretX = x - offset;
    }

    public TextRun run() { return run; }
    public float viewportWidth() { return width; }
    public float viewportOffset() { return offset; }
    public float caretX() { return caretX; }
    public float caretWidth() { return caretWidth; }
    public float contentWidth() { return carets.width(); }
    public boolean leadingAffinity() { return affinity; }
    RuntimeTextLayout.CaretLayout caretLayout() { return carets; }

    /** Visits visible segments in viewport-local coordinates, including disjoint bidi spans. */
    public void selection(RuntimeTextLayout.SelectionVisitor visitor) {
        Objects.requireNonNull(visitor);
        if (run.composing()) return;
        var draft = presentation.draft();
        span(Math.min(draft.anchor(), draft.caret()), Math.max(draft.anchor(), draft.caret()), visitor);
    }

    public void composition(RuntimeTextLayout.SelectionVisitor visitor) {
        Objects.requireNonNull(visitor);
        if (run.composing()) span(run.compositionStart(), run.compositionEnd(), visitor);
    }

    /** A block range is only meaningful if the platform blocks exactly partition preedit. */
    public void focusedCompositionBlock(RuntimeTextLayout.SelectionVisitor visitor) {
        Objects.requireNonNull(visitor);
        if (!run.composing()) return;
        var preedit = presentation.composition();
        if (preedit.focusedBlock() < 0) return;
        int position = 0, from = -1, to = -1;
        for (int i = 0; i < preedit.blocks().size(); i++) {
            String block = preedit.blocks().get(i);
            if (!preedit.text().startsWith(block, position)) return;
            if (i == preedit.focusedBlock()) { from = position; to = position + block.length(); }
            position += block.length();
        }
        if (position == preedit.text().length() && from >= 0) span(run.start + from, run.start + to, visitor);
    }

    private void span(int start, int end, RuntimeTextLayout.SelectionVisitor visitor) {
        carets.selection(start, end, (left, right) -> {
            float a = Math.max(0, left - offset), b = Math.min(width, right - offset);
            if (Float.isFinite(a) && Float.isFinite(b) && b > a) visitor.visit(a, b);
        });
    }

    RuntimeTextLayout.CaretLayout.Hit hit(float viewportX) {
        if (!Float.isFinite(viewportX) || run.composing()) return null;
        float x = (float) Math.min(Float.MAX_VALUE, (double) offset + Math.clamp(viewportX, 0f, width));
        return carets.hit(x);
    }

    /** Bound elapsed time and velocity; no movement for an inside or non-finite pointer. */
    static float dragOffset(float offset, float x, float content, float width, float caretWidth, long elapsedNanos) {
        if (!Float.isFinite(x) || elapsedNanos <= 0) return offset;
        double outside = x < 0 ? x : x > width ? (double) x - width : 0;
        if (outside == 0) return offset;
        double velocity = Math.copySign(Math.min(1_200, 80 + Math.abs(outside) * 8), outside);
        double seconds = Math.min(elapsedNanos, 50_000_000L) / 1_000_000_000.0;
        return clampOffset((double) offset + velocity * seconds, content, width, caretWidth);
    }

    private static float clampOffset(double next, float content, float width, float caretWidth) {
        return (float) Math.max(0, Math.min(next, Math.max(0, (double) content + caretWidth - width)));
    }

    static float keepVisible(float offset, float x, float content, float width, float caretWidth) {
        double next = offset;
        if (x < next) next = x;
        if (x > next + width - caretWidth) next = (double) x + caretWidth - width;
        return clampOffset(next, content, width, caretWidth);
    }

    /** One lazily allocated cache per active host lease, never per retained node. */
    static final class Viewport {
        private TextRun run;
        private UiTextEditorGeometry geometry;
        private UiTextEditorSession.Snapshot affinityDraft;
        private boolean affinity, dragging;
        private float offset;
        private RuntimeTextLayout.CaretLayout shapedCarets;
        private UiVisualCaretNavigation visualNavigation;
        private float width, caretWidth;

        TextRun textRun(UiTextEditorPresentation presentation) {
            if (run == null || !run.matches(presentation)) {
                run = new TextRun(presentation);
                geometry = null;
                shapedCarets = null;
                visualNavigation = null;
            }
            return run;
        }

        UiTextEditorGeometry layout(UiTextEditorPresentation presentation, TextRun expected,
                RuntimeTextLayout.CaretLayout carets, float width, float caretWidth) {
            if (textRun(presentation) != expected || carets == null || !Float.isFinite(width) || width <= 0
                    || !Float.isFinite(caretWidth) || caretWidth <= 0
                    || !Float.isFinite(carets.width()) || carets.width() < 0) return null;
            caretWidth = Math.min(caretWidth, width);
            if (shapedCarets != carets) visualNavigation = null;
            this.shapedCarets = carets;
            this.width = width;
            this.caretWidth = caretWidth;
            boolean leading = leadingAffinity(presentation);
            var old = geometry;
            if (old != null && old.presentation == presentation && old.carets == carets
                    && old.width == width && old.caretWidth == caretWidth && old.affinity == leading) return old;
            var next = new UiTextEditorGeometry(run, presentation, carets, width, caretWidth, offset, leading, dragging);
            offset = next.offset;
            return geometry = next;
        }

        boolean current(UiTextEditorGeometry expected, UiTextEditorPresentation presentation) {
            return expected != null && geometry == expected && expected.presentation == presentation;
        }

        /** Reuse the last shaped run across selection-only changes, never across text changes. */
        UiTextEditorGeometry pointerLayout(UiTextEditorPresentation presentation) {
            if (run == null || shapedCarets == null || !run.matches(presentation) || run.composing()) return null;
            return layout(presentation, run, shapedCarets, width, caretWidth);
        }

        boolean leadingAffinity(UiTextEditorPresentation presentation) {
            return presentation.editing() && !presentation.composition().active()
                    && affinityDraft == presentation.draft() && affinity;
        }

        /** Geometry must be current; stale or degenerate layout falls back to logical navigation. */
        RuntimeTextLayout.CaretLayout.Hit visualHit(UiTextEditorGeometry expected,
                UiTextEditorPresentation presentation, int direction, boolean boundary, boolean extend) {
            if (!current(expected, presentation) || expected.run.composing()) return null;
            if (visualNavigation == null) {
                visualNavigation = UiVisualCaretNavigation.build(run.text(), shapedCarets);
            }
            var draft = presentation.draft();
            if (boundary) return visualNavigation.boundary(direction);
            if (!extend && draft.anchor() != draft.caret()) {
                return visualNavigation.collapse(draft.anchor(), draft.caret(), direction);
            }
            return visualNavigation.move(draft.caret(), leadingAffinity(presentation), direction);
        }

        record DragHit(RuntimeTextLayout.CaretLayout.Hit hit, float offset) { }

        DragHit dragHit(UiTextEditorGeometry expected, float x, long elapsedNanos) {
            if (geometry != expected || expected == null || !Float.isFinite(x) || expected.run.composing()) return null;
            float next = dragOffset(offset, x, shapedCarets.width(), width, caretWidth, elapsedNanos);
            float contentX = (float) Math.min(Float.MAX_VALUE, (double) next + Math.clamp(x, 0f, width));
            return new DragHit(shapedCarets.hit(contentX), next);
        }

        void dragMoved(UiTextEditorSession.Snapshot draft, DragHit hit) {
            dragging = true;
            offset = hit.offset();
            // A word-snapped caret can differ from the raw hit. Use the affinity of
            // its selected edge, not the cluster on which the pointer happened to land.
            boolean leading = draft.caret() == hit.hit().offset() ? hit.hit().leadingAffinity()
                    : draft.caret() < draft.anchor();
            moved(draft, leading);
        }

        void endDrag() {
            if (!dragging) return;
            dragging = false;
            geometry = null;
        }

        void moved(UiTextEditorSession.Snapshot draft, boolean leading) {
            affinityDraft = draft;
            affinity = leading;
            geometry = null;
        }
    }
}
