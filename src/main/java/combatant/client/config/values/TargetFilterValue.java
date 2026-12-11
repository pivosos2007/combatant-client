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
import java.util.Map;

/**
 * Target filters over {@link TargetFilterFlag}. With {@code fixedPlayersOnly}
 * the effective value of {@code players_only} is forced on and
 * {@code mobs_only} forced off, and edits that contradict the fixed values
 * are prohibited; stored intent for other flags is unaffected.
 */
public final class TargetFilterValue extends FlagSetValue<TargetFilterFlag> {

    private final boolean fixedPlayersOnly;

    public TargetFilterValue(String name, Map<TargetFilterFlag, Boolean> initialOverrides, boolean fixedPlayersOnly) {
        super(name, List.of(TargetFilterFlag.values()), initialOverrides);
        this.fixedPlayersOnly = fixedPlayersOnly;
    }

    public boolean fixedPlayersOnly() {
        return fixedPlayersOnly;
    }

    @Override
    protected boolean effective(TargetFilterFlag member, boolean configured) {
        if (!fixedPlayersOnly) return configured;
        if (member == TargetFilterFlag.PLAYERS_ONLY) return true;
        if (member == TargetFilterFlag.MOBS_ONLY) return false;
        return configured;
    }

    @Override
    protected MutationResult checkMemberEdit(TargetFilterFlag member, boolean desired) {
        if (!fixedPlayersOnly) return null;
        boolean required = member == TargetFilterFlag.PLAYERS_ONLY ? true
                : member == TargetFilterFlag.MOBS_ONLY ? false : desired;
        if (desired != required) {
            return MutationResult.prohibited(Reason.of("target_filters.fixed_players", member.settingId()));
        }
        return null;
    }
}
