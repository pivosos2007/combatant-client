/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import java.util.List;
import java.util.Objects;

/** Complete computed difference from current live state to a profile; never a mutation. */
public record ProfileDiff(ProfileCategory category, List<ProfileDiffEntry> entries) {
    public ProfileDiff {
        category = Objects.requireNonNullElse(category, ProfileCategory.MODULES);
        entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
    }
    public boolean isEmpty() { return entries.isEmpty(); }
    public int changeCount() {
        int count = 0;
        for (ProfileDiffEntry entry : entries) count += entry.changes().size();
        return count;
    }
    public static ProfileDiff empty(ProfileCategory category) { return new ProfileDiff(category, List.of()); }
}
