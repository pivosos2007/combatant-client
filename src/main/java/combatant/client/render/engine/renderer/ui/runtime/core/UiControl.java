/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** A typed, controlled declaration. State and input dispatch belong to the native runtime. */
@FunctionalInterface
public interface UiControl<S extends UiControl.Snapshot> extends UiComponent<S> {
    /** Implementation hook. Consumers use render(), which also enforces family invariants. */
    UiNodeSpec present(S snapshot);

    @Override
    default UiNodeSpec render(S snapshot) {
        return Objects.requireNonNull(present(Objects.requireNonNull(snapshot, "control snapshot")), "control root");
    }

    /** Read-only input contract; implementations must not retain or mutate a model during rendering. */
    interface Snapshot {
        boolean disabled();
        boolean reducedMotion();
    }
}
