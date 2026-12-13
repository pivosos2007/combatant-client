/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Focus and clear are sibling native activation owners. Clearing is a host request. */
@FunctionalInterface
public interface UiSearchField<S extends UiSearchField.Snapshot> extends UiTextControl<String, S> {
    interface Snapshot extends UiTextField.Snapshot {
        String onClear();
        boolean canClear();
    }

    record State(String key, String value, String text, String onFocus, String onClear, boolean canClear,
                 boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "search field key");
            Objects.requireNonNull(value, "search field value");
            Objects.requireNonNull(text, "search field draft");
            new UiButton.Actions(onFocus);
            new UiButton.Actions(onClear);
        }
    }

    @Override default UiNodeSpec render(S snapshot) {
        Objects.requireNonNull(snapshot, "search field snapshot");
        TextControlContract.requireTextValue(snapshot);
        var focus = TextControlContract.focus(snapshot, "focus");
        var clear = new UiButton.State("clear", new UiButton.Actions(snapshot.onClear()),
                focus.disabled() || !snapshot.canClear(), snapshot.reducedMotion());
        UiNodeSpec root = UiTextControl.super.render(snapshot);
        ContainerContract.validatePassiveShell(root, snapshot.key(), UiNodeType.ROW);
        ContainerContract.validateChildren(root.children());
        if (root.children().size() != 2) throw new UiRuntimeException("Search field requires focus and clear siblings");
        TextControlContract.validateButton(root.children().get(0), focus);
        TextControlContract.validateButton(root.children().get(1), clear);
        return root;
    }
}
