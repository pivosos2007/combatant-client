/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.common.impl.TargetFilters;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.Reason;

import java.util.Map;

public final class TargetFilterValue extends BooleanMapValue {
    private final boolean fixedPlayersOnly;

    public TargetFilterValue(String name, Map<String, Boolean> defaults, boolean fixedPlayersOnly) {
        super(name, mergedDefaults(defaults));
        this.fixedPlayersOnly = fixedPlayersOnly;
    }

    private static Map<String, Boolean> mergedDefaults(Map<String, Boolean> overrides) {
        Map<String, Boolean> defaults = new TargetFilters().defaults();
        defaults.putAll(overrides);
        return defaults;
    }

    public boolean fixedPlayersOnly() {
        return fixedPlayersOnly;
    }

    /** Stored preference, including a value that is not effective while players-only is fixed. */
    public boolean configured(String key) {
        return super.get(key);
    }

    /** Value used by targeting. Fixed players-only modules ignore a stored mobs-only preference. */
    public boolean effective(String key) {
        if (fixedPlayersOnly && TargetFilters.PLAYERS_ONLY.equals(key)) return true;
        if (fixedPlayersOnly && TargetFilters.MOBS_ONLY.equals(key)) return false;
        return configured(key);
    }

    @Override
    public boolean get(String key) {
        return effective(key);
    }

    @Override
    public MutationResult set(String key, boolean val) {
        if (fixedPlayersOnly && (TargetFilters.PLAYERS_ONLY.equals(key) || TargetFilters.MOBS_ONLY.equals(key))) {
            boolean required = TargetFilters.PLAYERS_ONLY.equals(key);
            if (val != required) {
                return MutationResult.prohibited(Reason.of("target_filters.fixed_players", key));
            }
        }
        return super.set(key, val);
    }
}
