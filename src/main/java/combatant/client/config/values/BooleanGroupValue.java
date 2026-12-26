/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import java.util.List;

/**
 * Boolean multi-selection over caller-declared record members. Each member
 * carries its persisted id and default; modules hold member references and
 * never author raw maps.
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

    @Override
    public boolean supportsAtomicUiEdits() {
        return true;
    }

    @Override
    public BooleanGroupValue legacyKey(Member flag, String legacyKey) {
        super.legacyKey(flag, legacyKey);
        return this;
    }
}
