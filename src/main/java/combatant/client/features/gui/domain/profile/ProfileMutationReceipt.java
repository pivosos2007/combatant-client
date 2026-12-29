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

/** Result of a profile mutation that works on one descriptor. */
public record ProfileMutationReceipt(EditOutcome outcome, GuiProblem problem, String incidentId,
                                     ProfileDescriptor profile) {
    public ProfileMutationReceipt {
        Objects.requireNonNull(outcome, "outcome");
    }
    public static ProfileMutationReceipt applied(ProfileDescriptor profile) {
        return new ProfileMutationReceipt(EditOutcome.APPLIED, null, null, Objects.requireNonNull(profile));
    }
    public static ProfileMutationReceipt unchanged(ProfileDescriptor profile) {
        return new ProfileMutationReceipt(EditOutcome.UNCHANGED, null, null, profile);
    }
    public static ProfileMutationReceipt failed(GuiProblem problem, String incidentId) {
        return new ProfileMutationReceipt(EditOutcome.FAILED, Objects.requireNonNull(problem), incidentId, null);
    }
    public boolean isApplied() { return outcome == EditOutcome.APPLIED; }
}
