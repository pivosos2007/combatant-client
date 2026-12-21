/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat.protocol;

import combatant.client.config.values.FlagSetValue;

import java.util.List;

/** Typed protocol-heuristic source selection; declaration metadata lives in the protocol domain. */
public final class ProtocolHeuristicsValue extends FlagSetValue<CombatProtocolHeuristicSource> {
    public ProtocolHeuristicsValue(String name) {
        super(name, List.of(CombatProtocolHeuristicSource.values()));
    }
}
