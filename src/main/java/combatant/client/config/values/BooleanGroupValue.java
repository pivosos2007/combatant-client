/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.List;
import java.util.Map;

/**
 * Boolean group over caller-declared record members. Each member carries its
 * persisted id and default; modules declare the member list inline instead of
 * passing string-keyed default maps.
 */
public final class BooleanGroupValue extends FlagSetValue<BooleanGroupValue.Member> {

    /** One boolean-group member: stable persisted id plus its configured default. */
    public record Member(String settingId, boolean defaultEnabled) implements FlagSetValue.Flag {
        public static Member of(String settingId, boolean defaultEnabled) {
            return new Member(settingId, defaultEnabled);
        }
    }

    public BooleanGroupValue(String name, List<Member> members) {
        super(name, members);
    }

    public BooleanGroupValue(String name, List<Member> members, Map<Member, Boolean> initialOverrides) {
        super(name, members, initialOverrides);
    }

    @Override
    public boolean supportsAtomicUiEdits() {
        return true;
    }

    @Override
    public BooleanGroupValue legacyKeys(Map<Member, String> keys) {
        super.legacyKeys(keys);
        return this;
    }

    @Override
    public BooleanGroupValue legacyKeysById(Map<String, String> keys) {
        super.legacyKeysById(keys);
        return this;
    }
}
