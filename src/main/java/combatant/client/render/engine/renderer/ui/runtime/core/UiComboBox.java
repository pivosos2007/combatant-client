/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.List;
import java.util.Objects;

/** Select with a host-owned query draft and a separate native focus-request owner. */
@FunctionalInterface
public interface UiComboBox<K, S extends UiComboBox.Snapshot<K>> extends UiSelect<K, S> {
    interface Snapshot<K> extends UiSelect.Snapshot<K> {
        String selectedText();
        String query();
        String onFocus();
    }

    @Override default UiNodeSpec render(S snapshot) {
        return SelectionContract.render(this, snapshot, snapshot);
    }

    record State<K>(String key, K selected, boolean open, String onToggle, List<Option<K>> items,
                    String selectedText, String query, String onFocus,
                    boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot<K> {
        public State {
            SelectionContract.requireHeader(key, selected, onToggle);
            items = open ? List.copyOf(items) : List.of();
            Objects.requireNonNull(selectedText, "selected text");
            Objects.requireNonNull(query, "query draft");
            new UiButton.Actions(onFocus);
        }
    }
}
