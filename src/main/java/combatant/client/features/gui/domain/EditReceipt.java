/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Objects;

/** Receipt of an interactive edit attempt; only APPLIED is a successful write. */
public record EditReceipt(EditOutcome outcome, GuiProblem problem, String incidentId, boolean stateChanged) {

    public EditReceipt {
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == EditOutcome.APPLIED && stateChanged != true) {
            throw new IllegalArgumentException("Applied receipt must report a state change");
        }
    }

    public static EditReceipt applied() { return new EditReceipt(EditOutcome.APPLIED, null, null, true); }

    public static EditReceipt unchanged() { return new EditReceipt(EditOutcome.UNCHANGED, null, null, false); }

    public static EditReceipt prohibited(GuiProblem problem) {
        return new EditReceipt(EditOutcome.PROHIBITED, Objects.requireNonNull(problem), null, false);
    }

    public static EditReceipt invalid(GuiProblem problem) {
        return new EditReceipt(EditOutcome.INVALID, Objects.requireNonNull(problem), null, false);
    }

    public static EditReceipt failed(GuiProblem problem, String incidentId) {
        return new EditReceipt(EditOutcome.FAILED, Objects.requireNonNull(problem), incidentId, false);
    }

    public static EditReceipt failedAfterChange(GuiProblem problem, String incidentId) {
        return new EditReceipt(EditOutcome.FAILED, Objects.requireNonNull(problem), incidentId, true);
    }

    public boolean isApplied() { return outcome == EditOutcome.APPLIED; }

    public boolean isRejected() {
        return outcome == EditOutcome.PROHIBITED || outcome == EditOutcome.INVALID || outcome == EditOutcome.FAILED;
    }
}
