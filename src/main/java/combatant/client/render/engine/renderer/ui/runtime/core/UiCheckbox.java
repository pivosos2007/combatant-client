/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Extends the selectable control contract with an authoritative mixed-state flag. */
@FunctionalInterface
public interface UiCheckbox<S extends UiCheckbox.Snapshot> extends UiToggle<S> {
    interface Snapshot extends UiToggle.Snapshot {
        boolean indeterminate();
    }

    @Override default UiNodeSpec render(S snapshot) {
        return ButtonContract.render(this, snapshot, snapshot, snapshot);
    }

    record State(UiButton.State activation, boolean selected, boolean indeterminate) implements Snapshot {
        public State { Objects.requireNonNull(activation, "checkbox activation"); }
    }
}
