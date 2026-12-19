/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Typed members of the target-filter state. Persisted ids and defaults are
 * unchanged from the older map schema. Sections are part of the domain model
 * and expose typed enabling flags and stable member lists.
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

    private static final Map<Section, List<TargetFilterFlag>> FLAGS_BY_SECTION = buildFlagsBySection();

    /**
     * Logical grouping inside one shared target-filter state. {@code key} is
     * appended to the setting id for the section presenter; {@code i18nKey}
     * selects the existing section translation. The enabling flag is resolved
     * through a switch so enum initialization has no circular reference.
     */
    public enum Section {
        GENERAL("", "target"),
        PLAYERS("players", "target_players"),
        MOBS("mobs", "target_mobs"),
        MARKED("marked", "target_marked");

        private final String key;
        private final String i18nKey;

        Section(String key, String i18nKey) {
            this.key = key;
            this.i18nKey = i18nKey;
        }

        public String key() {
            return key;
        }

        public String i18nKey() {
            return i18nKey;
        }

        public TargetFilterFlag enabledFlag() {
            return switch (this) {
                case GENERAL -> null;
                case PLAYERS -> PLAYERS_ENABLED;
                case MOBS -> MOBS_ENABLED;
                case MARKED -> MARKED_ENABLED;
            };
        }

        public List<TargetFilterFlag> flags() {
            return FLAGS_BY_SECTION.get(this);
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

    private static Map<Section, List<TargetFilterFlag>> buildFlagsBySection() {
        EnumMap<Section, List<TargetFilterFlag>> grouped = new EnumMap<>(Section.class);
        for (Section section : Section.values()) grouped.put(section, new ArrayList<>());
        for (TargetFilterFlag flag : values()) grouped.get(flag.section).add(flag);
        EnumMap<Section, List<TargetFilterFlag>> frozen = new EnumMap<>(Section.class);
        for (Section section : Section.values()) frozen.put(section, List.copyOf(grouped.get(section)));
        return Collections.unmodifiableMap(frozen);
    }
}
