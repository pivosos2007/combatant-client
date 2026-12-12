/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;

/**
 * Borrowed owner-local presentation of a native editor. Preedit is not inserted into the draft.
 * Offsets are UTF-16; geometry is supplied by the text layout consumer. A null draft denotes
 * a terminal session. Reacquire from the current host; do not persist, log or transfer to a worker.
 * Identity is meaningful within a session. Stable text and composition references permit
 * independent invalidation of text layout and selection overlays.
 */
public record UiTextEditorPresentation(UiTextEditorSession.Snapshot draft, UiTextComposition composition,
                                       UiSettingBinding.Result result) {
    public UiTextEditorPresentation {
        java.util.Objects.requireNonNull(composition);
        if (draft == null && composition.active()) throw new IllegalArgumentException("Terminal editor preedit");
    }
    public boolean editing() { return draft != null; }
    @Override public String toString() { return "UiTextEditorPresentation"; }
}
