/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat.protocol;

import combatant.client.config.values.FlagSetValue;

public enum CombatProtocolHeuristicSource implements FlagSetValue.Flag {
    MESSAGES("messages"),
    OVERLAY("overlay"),
    BOSSBAR("bossbar");

    private final String key;

    CombatProtocolHeuristicSource(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    @Override
    public String settingId() {
        return key;
    }

    @Override
    public boolean defaultEnabled() {
        return this == BOSSBAR;
    }
}
