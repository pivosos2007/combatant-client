/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;

/**
 * Detached, text-free editor metadata for tracked presentation consumers. All change
 * stamps are monotonic within a host, including across close/reopen without a sampled
 * inactive frame. Only native presentation carries the draft, preedit and glyph geometry.
 * A terminal state exposes the generation and result, not selection or source revision.
 */
public record UiTextEditorState(long generation, boolean editing, long textRevision,
        long shapeRevision, long compositionRevision, long sourceRevision, int anchor, int caret,
        boolean composing, boolean dirty, boolean canUndo, boolean canRedo, boolean leadingAffinity,
        UiSettingBinding.Result result) {

    /** Lazily owned by one input host. Previous native references never escape this tracker. */
    static final class Tracker {
        private long clock;
        private UiTextEditorPresentation previous;
        private UiTextEditorState state;

        UiTextEditorState sample(UiTextEditorPresentation next, boolean leadingAffinity) {
            if (next == null) return null;
            leadingAffinity = next.editing() && !next.composition().active() && leadingAffinity;
            if (next == previous && state.leadingAffinity() == leadingAffinity) return state;
            long stamp = Math.incrementExact(clock);
            clock = stamp;
            var prior = state;
            long generation = prior == null ? stamp : prior.generation();
            var draft = next.draft();
            UiTextEditorState updated;
            if (draft == null) {
                updated = new UiTextEditorState(generation, false, 0, 0, 0, 0, -1, -1,
                        false, false, false, false, false, next.result());
            } else {
                var before = previous == null ? null : previous.draft();
                var composition = next.composition();
                var oldComposition = previous == null ? UiTextComposition.EMPTY : previous.composition();
                boolean textChanged = before == null || !before.text().equals(draft.text());
                boolean compositionChanged = before == null || !oldComposition.sameContent(composition);
                // A composition caret/block change does not reshape. Only its text or the
                // draft range it replaces can alter the combined text run. Conservative
                // invalidation is intentional when a changed draft is hidden by preedit.
                boolean shapeChanged = textChanged || !oldComposition.text().equals(composition.text())
                        || composition.active() && before != null
                        && (Math.min(before.anchor(), before.caret()) != Math.min(draft.anchor(), draft.caret())
                        || Math.max(before.anchor(), before.caret()) != Math.max(draft.anchor(), draft.caret()));
                updated = new UiTextEditorState(generation, true,
                        textChanged ? stamp : prior.textRevision(),
                        shapeChanged ? stamp : prior.shapeRevision(),
                        compositionChanged ? stamp : prior.compositionRevision(),
                        draft.sourceRevision(), draft.anchor(), draft.caret(), composition.active(), draft.dirty(),
                        draft.canUndo(), draft.canRedo(), leadingAffinity, next.result());
            }
            previous = next;
            if (updated.equals(prior)) return prior;
            return state = updated;
        }

        /** Drop native references after terminal retirement, retaining only numeric metadata
         * until the next sample can publish the terminal result in the same generation. */
        void forgetDraft() {
            if (previous != null && previous.editing()) previous = null;
        }

        /** A new editor or a released lease cannot reuse any previous change stamp. */
        void reset() { previous = null; state = null; }
    }
}
