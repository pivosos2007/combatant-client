/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.common.impl.TargetFilters;

import java.util.Map;

public final class TargetFilterValue extends BooleanMapValue {
    private final boolean fixedPlayersOnly;

    public TargetFilterValue(String name, Map<String, Boolean> defaults, boolean fixedPlayersOnly) {
        super(name, mergedDefaults(defaults, fixedPlayersOnly));
        this.fixedPlayersOnly = fixedPlayersOnly;
    }

    private static Map<String, Boolean> mergedDefaults(Map<String, Boolean> overrides, boolean fixedPlayersOnly) {
        Map<String, Boolean> defaults = new TargetFilters().defaults();
        defaults.putAll(overrides);
        if (fixedPlayersOnly) enforcePlayerFilter(defaults);
        return defaults;
    }

    private static void enforcePlayerFilter(Map<String, Boolean> candidate) {
        candidate.put(TargetFilters.PLAYERS_ONLY, true);
        candidate.put(TargetFilters.MOBS_ONLY, false);
    }

    @Override protected void normalizeOptions(Map<String, Boolean> candidate) {
        if (fixedPlayersOnly) enforcePlayerFilter(candidate);
    }

    @Override public boolean supportsAtomicUiEdits() { return true; }

    @Override public boolean isOptionWritable(String key) {
        return super.isOptionWritable(key) && (!fixedPlayersOnly
                || !TargetFilters.PLAYERS_ONLY.equals(key) && !TargetFilters.MOBS_ONLY.equals(key));
    }

    public boolean fixedPlayersOnly() {
        return fixedPlayersOnly;
    }

}
