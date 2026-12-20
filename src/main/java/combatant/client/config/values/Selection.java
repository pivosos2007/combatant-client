/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;

import java.util.List;
import java.util.Objects;

/**
 * One selection contract for every value that picks a single option: fixed
 * modes, enums, dynamic/provider-backed modes. Presenters consume only this
 * interface; option ids are stable persisted keys, labels are display text.
 * A selected id that is absent from {@link #options()} is unavailable intent,
 * never silently rewritten to the first option.
 */
public interface Selection {

    /** One selectable (or explicitly disabled) option. A null label means the presenter resolves i18n by id. */
    record Option(String id, String label, boolean selectable, Reason disabledReason) {
        public Option {
            Objects.requireNonNull(id, "id");
            if (selectable && disabledReason != null) {
                throw new IllegalArgumentException("Selectable option cannot carry a disabled reason: " + id);
            }
            if (!selectable && disabledReason == null) {
                throw new IllegalArgumentException("Disabled option requires a reason: " + id);
            }
        }

        public static Option of(String id, String label) {
            return new Option(id, label, true, null);
        }

        public static Option disabled(String id, String label, Reason reason) {
            return new Option(id, label, false, Objects.requireNonNull(reason, "reason"));
        }
    }

    /** Current options in display order. Never synthesizes the selected id when it is missing. */
    List<Option> options();

    /** Persisted selected id, or null when nothing was ever selected. */
    String selectedId();

    /** Interactive selection. Unknown or unselectable ids are refused without touching state. */
    MutationResult select(String id);

    /** True when the current selected id is present among the current options. */
    default boolean isSelectionAvailable() {
        String selected = selectedId();
        if (selected == null) return false;
        for (Option option : options()) {
            if (option.id().equals(selected)) return option.selectable();
        }
        return false;
    }

    /** Display label for an id: the option label when known, otherwise the id itself. */
    default String optionLabel(String id) {
        if (id == null) return "";
        for (Option option : options()) {
            if (option.id().equals(id)) return option.label() != null ? option.label() : id;
        }
        return id;
    }
}
