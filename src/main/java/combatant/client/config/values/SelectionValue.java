/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.SettingStatus;

import java.util.List;

/**
 * Unified single-selection contract implemented by both fixed enum values
 * ({@link EnumValue}) and string/dynamic option values ({@link ModeValue}).
 */
public interface SelectionValue<T> {

    /** Returns the underlying {@link ConfigValue} instance. */
    ConfigValue<T> asConfigValue();

    /** Returns the ordered option IDs currently known to this selection. */
    List<String> optionIds();

    /** Returns the ordered option IDs currently visible for presentation. */
    default List<String> visibleOptionIds() {
        List<String> all = optionIds();
        return all.stream().filter(id -> optionStatus(id).visible()).toList();
    }

    /** Returns the stable persisted ID of the currently selected option. */
    String selectedId();

    /**
     * Returns {@code true} when {@link #selectedId()} is currently offered by the
     * backing option set or live dynamic provider, or {@code false} when a persisted
     * dynamic choice is temporarily missing from the provider.
     */
    default boolean isSelectionAvailable() {
        return optionIds().contains(selectedId());
    }

    /** Returns an optional explicit display label for {@code optionId}, or {@code null} to use localization. */
    default String optionLabel(String optionId) {
        return null;
    }

    /** Returns per-option visibility, editability, and applicability status. */
    default SettingStatus optionStatus(String optionId) {
        return SettingStatus.healthy(true);
    }

    /** Selects the option identified by {@code optionId} under {@code policy}. */
    MutationResult selectById(String optionId, MutationPolicy policy);

    /** Selects the option identified by {@code optionId} using {@link MutationPolicy#INTERACTIVE}. */
    default MutationResult selectById(String optionId) {
        return selectById(optionId, MutationPolicy.INTERACTIVE);
    }
}
