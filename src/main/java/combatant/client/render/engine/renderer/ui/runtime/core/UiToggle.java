/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Selection is supplied by the host. Activation requests a change; rendering never flips it. */
@FunctionalInterface
public interface UiToggle<S extends UiToggle.Snapshot> extends UiButton<S> {
    interface Snapshot extends UiButton.Snapshot {
        boolean selected();
    }

    @Override default UiNodeSpec render(S snapshot) {
        return ButtonContract.render(this, snapshot, snapshot, null);
    }

    record State(UiButton.State activation, boolean selected) implements Snapshot {
        public State { Objects.requireNonNull(activation, "toggle activation"); }
    }
}
