/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

/** Counts reported by a partial profile apply operation. */
public record ProfileApplyResult(int appliedOwners, int missingOwners, int missingValues,
                                 int rejectedValues, int preservedIntentValues) {
    public ProfileApplyResult {
        if (appliedOwners < 0 || missingOwners < 0 || missingValues < 0
                || rejectedValues < 0 || preservedIntentValues < 0) {
            throw new IllegalArgumentException("Profile apply counts must be nonnegative");
        }
    }
    public boolean hasLosses() {
        return missingOwners > 0 || missingValues > 0 || rejectedValues > 0;
    }
}
