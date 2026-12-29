/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.GuiProblem;
import java.util.Objects;

/** Result of applying a stored profile, including partial counts and failure details. */
public record ProfileApplyReceipt(EditOutcome outcome, GuiProblem problem, String incidentId,
                                  ProfileApplyResult result) {
    public ProfileApplyReceipt {
        Objects.requireNonNull(outcome, "outcome");
    }
    public static ProfileApplyReceipt applied(ProfileApplyResult result) {
        return new ProfileApplyReceipt(EditOutcome.APPLIED, null, null, Objects.requireNonNull(result));
    }
    public static ProfileApplyReceipt failed(GuiProblem problem, String incidentId) {
        return new ProfileApplyReceipt(EditOutcome.FAILED, Objects.requireNonNull(problem), incidentId, null);
    }
    public boolean isApplied() { return outcome == EditOutcome.APPLIED; }
}
