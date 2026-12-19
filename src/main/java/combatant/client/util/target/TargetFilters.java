/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.target;

import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.TargetFilterFlag.Section;
import combatant.client.features.relations.CategoryType;

import java.util.List;
import java.util.function.Predicate;

/**
 * Target-filter domain rules over typed {@link TargetFilterFlag} members.
 * Behaviour is identical to the legacy string-keyed schema.
 */
public final class TargetFilters {

    private static final List<TargetFilterFlag> PLAYER_ONLY = List.of(TargetFilterFlag.ONLY_FRIENDS,
            TargetFilterFlag.ONLY_STAFF, TargetFilterFlag.ONLY_ENEMIES, TargetFilterFlag.ONLY_TEAMMATES,
            TargetFilterFlag.ONLY_OTHER_PLAYERS);
    private static final List<TargetFilterFlag> PLAYER_IGNORE = List.of(TargetFilterFlag.IGNORE_FRIENDS,
            TargetFilterFlag.IGNORE_STAFF, TargetFilterFlag.IGNORE_ENEMIES, TargetFilterFlag.IGNORE_TEAMMATES,
            TargetFilterFlag.IGNORE_OTHER_PLAYERS);
    private static final List<TargetFilterFlag> MOB_ONLY = List.of(TargetFilterFlag.ONLY_HOSTILE,
            TargetFilterFlag.ONLY_NEUTRAL, TargetFilterFlag.ONLY_FRIENDLY);
    private static final List<TargetFilterFlag> MOB_IGNORE = List.of(TargetFilterFlag.IGNORE_HOSTILE,
            TargetFilterFlag.IGNORE_NEUTRAL, TargetFilterFlag.IGNORE_FRIENDLY);

    public enum Disposition { HOSTILE, NEUTRAL, FRIENDLY }

    private TargetFilters() {
    }

    public static boolean selectsPlayers(Predicate<TargetFilterFlag> flags) {
        return (!flags.test(TargetFilterFlag.MOBS_ONLY) || flags.test(TargetFilterFlag.PLAYERS_ONLY))
                && flags.test(TargetFilterFlag.PLAYERS_ENABLED) && PLAYER_ONLY.stream().anyMatch(flags);
    }

    public static boolean optionVisible(Section section, TargetFilterFlag flag, Predicate<TargetFilterFlag> flags,
                                        boolean fixedPlayersOnly) {
        if (flag == null || flag.section() != section) return false;
        if (flag.settingId().equals(section.enabledKey)) return true;
        if (section.enabledKey != null && !flags.test(TargetFilterFlag.bySettingId(section.enabledKey))) return false;
        if (flag == TargetFilterFlag.PLAYERS_ONLY) {
            return !fixedPlayersOnly && (flags.test(TargetFilterFlag.PLAYERS_ONLY) || !flags.test(TargetFilterFlag.MOBS_ONLY));
        }
        if (flag == TargetFilterFlag.MOBS_ONLY) return !fixedPlayersOnly && !flags.test(TargetFilterFlag.PLAYERS_ONLY);
        int playerSelection = PLAYER_ONLY.indexOf(flag);
        if (playerSelection >= 0) {
            return selectsPlayers(flags) || !flags.test(PLAYER_IGNORE.get(playerSelection));
        }
        int mobSelection = MOB_ONLY.indexOf(flag);
        if (mobSelection >= 0) {
            return MOB_ONLY.stream().anyMatch(flags) || !flags.test(MOB_IGNORE.get(mobSelection));
        }
        if (PLAYER_IGNORE.contains(flag)) return !selectsPlayers(flags);
        if (MOB_IGNORE.contains(flag)) return MOB_ONLY.stream().noneMatch(flags);
        if (flag == TargetFilterFlag.ONLY_NAKED) {
            return flags.test(TargetFilterFlag.ONLY_NAKED) || !flags.test(TargetFilterFlag.IGNORE_NAKED);
        }
        if (flag == TargetFilterFlag.IGNORE_NAKED) return !flags.test(TargetFilterFlag.ONLY_NAKED);
        if (flag == TargetFilterFlag.ONLY_MARKED) {
            return flags.test(TargetFilterFlag.ONLY_MARKED) || !flags.test(TargetFilterFlag.IGNORE_MARKED);
        }
        if (flag == TargetFilterFlag.IGNORE_MARKED) return !flags.test(TargetFilterFlag.ONLY_MARKED);
        return true;
    }

    public static boolean sectionVisible(Section section, Predicate<TargetFilterFlag> flags, boolean fixedPlayersOnly) {
        return switch (section) {
            case PLAYERS -> !flags.test(TargetFilterFlag.MOBS_ONLY) || fixedPlayersOnly || flags.test(TargetFilterFlag.PLAYERS_ONLY);
            case MOBS -> !fixedPlayersOnly && !flags.test(TargetFilterFlag.PLAYERS_ONLY);
            default -> true;
        };
    }

    public static boolean accepts(Predicate<TargetFilterFlag> flags, boolean player, CategoryType category,
                                  boolean naked, Disposition disposition, boolean marked, boolean invisible) {
        if (!player && flags.test(TargetFilterFlag.PLAYERS_ONLY)) return false;
        if (player && flags.test(TargetFilterFlag.MOBS_ONLY) && !flags.test(TargetFilterFlag.PLAYERS_ONLY)) return false;
        if (flags.test(TargetFilterFlag.IGNORE_INVISIBLE) && invisible) return false;
        if (flags.test(TargetFilterFlag.MARKED_ENABLED)) {
            if (flags.test(TargetFilterFlag.ONLY_MARKED) ? !marked : flags.test(TargetFilterFlag.IGNORE_MARKED) && marked) return false;
        }
        if (player && flags.test(TargetFilterFlag.PLAYERS_ENABLED)) {
            boolean selectedPlayers = selectsPlayers(flags);
            int index = switch (category) {
                case FRIEND -> 0;
                case STAFF -> 1;
                case ENEMY, BEDWARS_ENEMY -> 2;
                case BEDWARS_SELF -> 3;
                case DEFAULT -> 4;
            };
            if (selectedPlayers ? !flags.test(PLAYER_ONLY.get(index)) : flags.test(PLAYER_IGNORE.get(index))) return false;
            if (flags.test(TargetFilterFlag.ONLY_NAKED) ? !naked : flags.test(TargetFilterFlag.IGNORE_NAKED) && naked) return false;
        }
        if (!player && flags.test(TargetFilterFlag.MOBS_ENABLED)) {
            int index = disposition.ordinal();
            if (MOB_ONLY.stream().anyMatch(flags)) return flags.test(MOB_ONLY.get(index));
            return !flags.test(MOB_IGNORE.get(index));
        }
        return true;
    }
}
