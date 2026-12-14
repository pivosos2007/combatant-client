/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import java.util.Objects;

/**
 * Outcome of an interactive mutation attempt.
 * {@link #stateChanged()} reports whether underlying state was mutated (true for {@link Outcome#APPLIED}
 * and for {@link Outcome#FAILED} when the failure occurred after state mutation).
 */
public record MutationResult(Outcome outcome, Reason reason, String incidentId, boolean stateChanged) {

    public enum Outcome { APPLIED, UNCHANGED, PROHIBITED, INVALID, FAILED }

    public MutationResult(Outcome outcome, Reason reason, String incidentId) {
        this(outcome, reason, incidentId, outcome == Outcome.APPLIED);
    }

    public MutationResult {
        Objects.requireNonNull(outcome, "outcome");
    }

    public static MutationResult applied() { return new MutationResult(Outcome.APPLIED, null, null, true); }

    public static MutationResult unchanged() { return new MutationResult(Outcome.UNCHANGED, null, null, false); }

    public static MutationResult prohibited(Reason reason) {
        return new MutationResult(Outcome.PROHIBITED, Objects.requireNonNull(reason), null, false);
    }

    public static MutationResult invalid(Reason reason) {
        return new MutationResult(Outcome.INVALID, Objects.requireNonNull(reason), null, false);
    }

    public static MutationResult failed(Reason reason, String incidentId) {
        return new MutationResult(Outcome.FAILED, Objects.requireNonNull(reason), incidentId, false);
    }

    public static MutationResult failedAfterMutation(Reason reason, String incidentId) {
        return new MutationResult(Outcome.FAILED, Objects.requireNonNull(reason), incidentId, true);
    }

    public boolean isApplied() { return outcome == Outcome.APPLIED; }

    /** True when the request was refused or could not be completed. */
    public boolean isRejected() { return outcome != Outcome.APPLIED && outcome != Outcome.UNCHANGED; }
}
