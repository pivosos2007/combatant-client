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
import java.util.function.BooleanSupplier;

/**
 * Semantic multi-selection group shared by configuration values, persistence
 * and presentation. Members are stable typed handles; sections describe the
 * logical grouping and visibility of those handles without owning state.
 */
public interface OptionGroupValue {

    ConfigValue<?> configValue();

    List<OptionSection> sections();

    List<OptionHandle> options();

    MutationResult applySelection(List<OptionChange> changes);

    boolean supportsAtomicUiEdits();

    final class OptionSection {
        private final String key;
        private final String i18nKey;
        private final BooleanSupplier visible;
        private volatile List<OptionHandle> options;

        public OptionSection(String key, String i18nKey, BooleanSupplier visible, List<OptionHandle> options) {
            this.key = Objects.requireNonNull(key, "key");
            this.i18nKey = i18nKey;
            this.visible = visible == null ? () -> true : visible;
            this.options = List.copyOf(Objects.requireNonNull(options, "options"));
        }

        void replaceOptions(List<OptionHandle> options) {
            this.options = List.copyOf(Objects.requireNonNull(options, "options"));
        }

        /** Suffix appended to the setting id; empty for the primary section. */
        public String key() {
            return key;
        }

        public String i18nKey() {
            return i18nKey;
        }

        public boolean visible() {
            return visible.getAsBoolean();
        }

        public List<OptionHandle> options() {
            return options;
        }
    }

    record OptionChange(OptionHandle option, boolean selected) {
    }

    interface OptionHandle {
        String id();

        /** Effective selection used by gameplay and display. */
        boolean selected();

        /** Persisted intent; may differ from {@link #selected()} when a value is forced. */
        boolean configured();

        default boolean visible() {
            return true;
        }

        default boolean writable() {
            return disabledReason() == null;
        }

        default Reason disabledReason() {
            return null;
        }

        MutationResult set(boolean selected);

        default MutationResult toggle() {
            return set(!selected());
        }
    }
}
