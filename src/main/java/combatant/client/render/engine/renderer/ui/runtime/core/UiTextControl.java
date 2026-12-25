/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Controlled text presentation over a host-owned value and possibly uncommitted draft. */
@FunctionalInterface
public interface UiTextControl<T, S extends UiTextControl.Snapshot<T>> extends UiValueControl<T, S> {
    interface Snapshot<T> extends UiValueControl.Snapshot<T> {
        String key();
        String text();
        String onFocus();
    }
}

final class TextControlContract {
    private TextControlContract() { }

    static UiButton.State focus(UiTextControl.Snapshot<?> snapshot, String localKey) {
        Objects.requireNonNull(snapshot, "text control snapshot");
        Objects.requireNonNull(snapshot.key(), "text control key");
        Objects.requireNonNull(snapshot.text(), "text control draft");
        return new UiButton.State(localKey, new UiButton.Actions(snapshot.onFocus()),
                snapshot.disabled() || snapshot.readOnly(), snapshot.reducedMotion());
    }

    static void requireTextValue(UiTextControl.Snapshot<String> snapshot) {
        Objects.requireNonNull(snapshot.value(), "text control value");
    }

    static void validateButton(UiNodeSpec node, UiButton.State state) {
        ButtonContract.validate(node, state, UiButton.stateValues(state));
    }
}
