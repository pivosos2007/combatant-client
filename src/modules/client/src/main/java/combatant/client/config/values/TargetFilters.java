/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.config.values;

import combatant.client.config.model.Reason;
import combatant.client.features.relations.CategoryType;

import java.util.List;

/**
 * Target-filter domain rules over {@link TargetFilterValue}: player/mob
 * category handling, section and option visibility, fixed players-only
 * policy, and candidate acceptance.
 */
public final class TargetFilters {

    private static final List<TargetFilterFlag> PLAYER_ONLY = List.of(
            TargetFilterFlag.ONLY_FRIENDS, TargetFilterFlag.ONLY_STAFF, TargetFilterFlag.ONLY_ENEMIES,
            TargetFilterFlag.ONLY_TEAMMATES, TargetFilterFlag.ONLY_OTHER_PLAYERS);
    private static final List<TargetFilterFlag> PLAYER_IGNORE = List.of(
            TargetFilterFlag.IGNORE_FRIENDS, TargetFilterFlag.IGNORE_STAFF, TargetFilterFlag.IGNORE_ENEMIES,
            TargetFilterFlag.IGNORE_TEAMMATES, TargetFilterFlag.IGNORE_OTHER_PLAYERS);
    private static final List<TargetFilterFlag> MOB_ONLY = List.of(
            TargetFilterFlag.ONLY_HOSTILE, TargetFilterFlag.ONLY_NEUTRAL, TargetFilterFlag.ONLY_FRIENDLY);
    private static final List<TargetFilterFlag> MOB_IGNORE = List.of(
            TargetFilterFlag.IGNORE_HOSTILE, TargetFilterFlag.IGNORE_NEUTRAL, TargetFilterFlag.IGNORE_FRIENDLY);

    public enum Disposition { HOSTILE, NEUTRAL, FRIENDLY }

    private TargetFilters() {
    }

    public static boolean selectsPlayers(TargetFilterValue filters) {
        return (!filters.get(TargetFilterFlag.MOBS_ONLY) || filters.get(TargetFilterFlag.PLAYERS_ONLY))
                && filters.get(TargetFilterFlag.PLAYERS_ENABLED)
                && PLAYER_ONLY.stream().anyMatch(filters::get);
    }

    public static boolean optionVisible(TargetFilterValue filters, TargetFilterFlag key) {
        if (filters == null || key == null) return false;
        TargetFilterFlag.Section section = key.section();
        if (!section.flags().contains(key)) return false;
        TargetFilterFlag enabled = section.enabledFlag();
        if (key == enabled) return true;
        if (enabled != null && !filters.get(enabled)) return false;
        if (key == TargetFilterFlag.PLAYERS_ONLY) {
            return !filters.fixedPlayersOnly()
                    && (filters.get(TargetFilterFlag.PLAYERS_ONLY) || !filters.get(TargetFilterFlag.MOBS_ONLY));
        }
        if (key == TargetFilterFlag.MOBS_ONLY) {
            return !filters.fixedPlayersOnly() && !filters.get(TargetFilterFlag.PLAYERS_ONLY);
        }
        int playerSelection = PLAYER_ONLY.indexOf(key);
        if (playerSelection >= 0) {
            return selectsPlayers(filters) || !filters.get(PLAYER_IGNORE.get(playerSelection));
        }
        int mobSelection = MOB_ONLY.indexOf(key);
        if (mobSelection >= 0) {
            return MOB_ONLY.stream().anyMatch(filters::get) || !filters.get(MOB_IGNORE.get(mobSelection));
        }
        if (PLAYER_IGNORE.contains(key)) return !selectsPlayers(filters);
        if (MOB_IGNORE.contains(key)) return MOB_ONLY.stream().noneMatch(filters::get);
        if (key == TargetFilterFlag.ONLY_NAKED) {
            return filters.get(TargetFilterFlag.ONLY_NAKED) || !filters.get(TargetFilterFlag.IGNORE_NAKED);
        }
        if (key == TargetFilterFlag.IGNORE_NAKED) return !filters.get(TargetFilterFlag.ONLY_NAKED);
        if (key == TargetFilterFlag.ONLY_MARKED) {
            return filters.get(TargetFilterFlag.ONLY_MARKED) || !filters.get(TargetFilterFlag.IGNORE_MARKED);
        }
        if (key == TargetFilterFlag.IGNORE_MARKED) return !filters.get(TargetFilterFlag.ONLY_MARKED);
        return true;
    }

    public static boolean sectionVisible(TargetFilterValue filters, TargetFilterFlag.Section section) {
        if (filters == null || section == null) return false;
        return switch (section) {
            case PLAYERS -> !filters.get(TargetFilterFlag.MOBS_ONLY)
                    || filters.fixedPlayersOnly()
                    || filters.get(TargetFilterFlag.PLAYERS_ONLY);
            case MOBS -> !filters.fixedPlayersOnly() && !filters.get(TargetFilterFlag.PLAYERS_ONLY);
            default -> true;
        };
    }

    /** Refusal for an interactive write; persisted loads keep the stored intent. */
    public static Reason editRefusal(TargetFilterValue filters, TargetFilterFlag flag, boolean desired) {
        if (filters == null || flag == null || !filters.fixedPlayersOnly()) return null;
        if (flag == TargetFilterFlag.PLAYERS_ONLY && !desired) {
            return Reason.of("target_filters.fixed_players", flag.settingId());
        }
        if (flag == TargetFilterFlag.MOBS_ONLY && desired) {
            return Reason.of("target_filters.fixed_players", flag.settingId());
        }
        return null;
    }

    /** Per-option presentation disable reason; fixed flags cannot be edited. */
    public static Reason optionDisabledReason(TargetFilterValue filters, TargetFilterFlag flag) {
        if (filters == null || flag == null || !filters.fixedPlayersOnly()) return null;
        if (flag == TargetFilterFlag.PLAYERS_ONLY || flag == TargetFilterFlag.MOBS_ONLY) {
            return Reason.of("target_filters.fixed_players", flag.settingId());
        }
        return null;
    }

    public static boolean accepts(TargetFilterValue filters, boolean player, CategoryType category,
                                  boolean naked, Disposition disposition, boolean marked, boolean invisible) {
        if (!player && filters.get(TargetFilterFlag.PLAYERS_ONLY)) return false;
        if (player && filters.get(TargetFilterFlag.MOBS_ONLY) && !filters.get(TargetFilterFlag.PLAYERS_ONLY)) {
            return false;
        }
        if (filters.get(TargetFilterFlag.IGNORE_INVISIBLE) && invisible) return false;
        if (filters.get(TargetFilterFlag.MARKED_ENABLED)) {
            if (filters.get(TargetFilterFlag.ONLY_MARKED) ? !marked
                    : filters.get(TargetFilterFlag.IGNORE_MARKED) && marked) return false;
        }
        if (player && filters.get(TargetFilterFlag.PLAYERS_ENABLED)) {
            boolean selectedPlayers = selectsPlayers(filters);
            int index = switch (category) {
                case FRIEND -> 0;
                case STAFF -> 1;
                case ENEMY, BEDWARS_ENEMY -> 2;
                case BEDWARS_SELF -> 3;
                case DEFAULT -> 4;
            };
            if (selectedPlayers ? !filters.get(PLAYER_ONLY.get(index))
                    : filters.get(PLAYER_IGNORE.get(index))) return false;
            if (filters.get(TargetFilterFlag.ONLY_NAKED) ? !naked
                    : filters.get(TargetFilterFlag.IGNORE_NAKED) && naked) return false;
        }
        if (!player && filters.get(TargetFilterFlag.MOBS_ENABLED)) {
            int index = disposition.ordinal();
            if (MOB_ONLY.stream().anyMatch(filters::get)) return filters.get(MOB_ONLY.get(index));
            return !filters.get(MOB_IGNORE.get(index));
        }
        return true;
    }
}
