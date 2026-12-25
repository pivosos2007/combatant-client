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
 * interface; option ids are stable persisted keys, values are the caller's
 * typed option payloads, labels are display text, visibility controls
 * presentation, and editability carries an explicit refusal reason.
 * A selected id that is absent from {@link #options()} is unavailable intent,
 * never silently rewritten to the first option.
 */
public interface Selection<T> {

    /**
     * One typed option. A null label means the presenter resolves i18n by id.
     * Hidden options stay absent from presentation but hiding alone never
     * prohibits mutation; non-editable options carry a refusal reason.
     */
    record Option<T>(String id, T value, String label, boolean visible, boolean editable, Reason refusalReason) {
        public Option {
            Objects.requireNonNull(id, "id");
            if (editable && refusalReason != null) {
                throw new IllegalArgumentException("Editable option cannot carry a refusal reason: " + id);
            }
            if (!editable && refusalReason == null) {
                throw new IllegalArgumentException("Non-editable option requires a refusal reason: " + id);
            }
        }

        public static <T> Option<T> of(String id, T value, String label) {
            return new Option<>(id, value, label, true, true, null);
        }

        public static <T> Option<T> disabled(String id, T value, String label, Reason reason) {
            return new Option<>(id, value, label, true, false, Objects.requireNonNull(reason, "reason"));
        }

        public Option<T> withVisible(boolean visible) {
            return this.visible == visible
                    ? this
                    : new Option<>(id, value, label, visible, editable, refusalReason);
        }
    }

    /** Current options in display order. Never synthesizes the selected id when it is missing. */
    List<Option<T>> options();

    /** Persisted selected id, or null when nothing was ever selected. */
    String selectedId();

    /** Interactive selection. Unknown or non-editable ids are refused without touching state. */
    MutationResult select(String id);

    /** True when the current selected id is present among the current options and editable. */
    default boolean isSelectionAvailable() {
        String selected = selectedId();
        if (selected == null) return false;
        for (Option<T> option : options()) {
            if (option.id().equals(selected)) return option.editable();
        }
        return false;
    }

    /** Display label for an id: the option label when known, otherwise the id itself. */
    default String optionLabel(String id) {
        if (id == null) return "";
        for (Option<T> option : options()) {
            if (option.id().equals(id)) return option.label() != null ? option.label() : id;
        }
        return id;
    }
}
