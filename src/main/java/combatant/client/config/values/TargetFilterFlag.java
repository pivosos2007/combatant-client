/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.List;

/**
 * Typed members of a target-filter flag set. Setting ids are the persisted
 * keys and match the legacy string ids exactly; defaults and section
 * membership preserve the previous target-filter schema.
 */
public enum TargetFilterFlag implements FlagSetValue.Flag {

    PLAYERS_ONLY("players_only", true, Section.GENERAL),
    MOBS_ONLY("mobs_only", false, Section.GENERAL),
    VISIBLE_ONLY("visible_only", false, Section.GENERAL),
    IGNORE_INVISIBLE("ignore_invisible", false, Section.GENERAL),

    PLAYERS_ENABLED("player_filters", true, Section.PLAYERS),
    ONLY_FRIENDS("only_friends", false, Section.PLAYERS),
    ONLY_STAFF("only_staff", false, Section.PLAYERS),
    ONLY_ENEMIES("only_enemies", false, Section.PLAYERS),
    ONLY_TEAMMATES("only_teammates", false, Section.PLAYERS),
    ONLY_OTHER_PLAYERS("only_other_players", false, Section.PLAYERS),
    IGNORE_FRIENDS("ignore_friends", true, Section.PLAYERS),
    IGNORE_STAFF("ignore_staff", true, Section.PLAYERS),
    IGNORE_ENEMIES("ignore_enemies", false, Section.PLAYERS),
    IGNORE_TEAMMATES("ignore_teammates", true, Section.PLAYERS),
    IGNORE_OTHER_PLAYERS("ignore_other_players", false, Section.PLAYERS),
    ONLY_NAKED("only_naked", false, Section.PLAYERS),
    IGNORE_NAKED("ignore_naked", false, Section.PLAYERS),

    MOBS_ENABLED("mob_filters", true, Section.MOBS),
    ONLY_HOSTILE("only_hostile", false, Section.MOBS),
    ONLY_NEUTRAL("only_neutral", false, Section.MOBS),
    ONLY_FRIENDLY("only_friendly", false, Section.MOBS),
    IGNORE_HOSTILE("ignore_hostile", false, Section.MOBS),
    IGNORE_NEUTRAL("ignore_neutral", false, Section.MOBS),
    IGNORE_FRIENDLY("ignore_friendly", false, Section.MOBS),

    MARKED_ENABLED("marked_filters", true, Section.MARKED),
    ONLY_MARKED("only_marked", false, Section.MARKED),
    IGNORE_MARKED("ignore_entities", false, Section.MARKED);

    /**
     * Presenter grouping for the target-filter flags. {@code enabledKey} is
     * the setting id of the flag that enables the section, or null for the
     * always-shown general section.
     */
    public enum Section {
        GENERAL("target", null),
        PLAYERS("target_players", "player_filters"),
        MOBS("target_mobs", "mob_filters"),
        MARKED("target_marked", "marked_filters");

        public final String i18nKey;
        public final String enabledKey;

        Section(String i18nKey, String enabledKey) {
            this.i18nKey = i18nKey;
            this.enabledKey = enabledKey;
        }

        /** Flags belonging to this section, in declaration order. */
        public List<TargetFilterFlag> flags() {
            List<TargetFilterFlag> flags = new java.util.ArrayList<>();
            for (TargetFilterFlag flag : TargetFilterFlag.values()) {
                if (flag.section == this) flags.add(flag);
            }
            return List.copyOf(flags);
        }
    }

    private final String settingId;
    private final boolean defaultEnabled;
    private final Section section;

    TargetFilterFlag(String settingId, boolean defaultEnabled, Section section) {
        this.settingId = settingId;
        this.defaultEnabled = defaultEnabled;
        this.section = section;
    }

    @Override
    public String settingId() {
        return settingId;
    }

    @Override
    public boolean defaultEnabled() {
        return defaultEnabled;
    }

    public Section section() {
        return section;
    }

    public static TargetFilterFlag bySettingId(String settingId) {
        if (settingId == null) return null;
        for (TargetFilterFlag flag : values()) {
            if (flag.settingId.equals(settingId)) return flag;
        }
        return null;
    }
}
