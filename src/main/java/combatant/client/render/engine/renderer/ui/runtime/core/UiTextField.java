/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** A single native focus-request owner with passive text decoration. */
@FunctionalInterface
public interface UiTextField<S extends UiTextField.Snapshot> extends UiTextControl<String, S> {
    interface Snapshot extends UiTextControl.Snapshot<String> { }

    record State(String key, String value, String text, String onFocus,
                 boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "text field key");
            Objects.requireNonNull(value, "text field value");
            Objects.requireNonNull(text, "text field draft");
            new UiButton.Actions(onFocus);
        }
    }

    @Override default UiNodeSpec render(S snapshot) {
        Objects.requireNonNull(snapshot, "text field snapshot");
        TextControlContract.requireTextValue(snapshot);
        var focus = TextControlContract.focus(snapshot, snapshot.key());
        UiNodeSpec root = UiTextControl.super.render(snapshot);
        TextControlContract.validateButton(root, focus);
        return root;
    }
}
