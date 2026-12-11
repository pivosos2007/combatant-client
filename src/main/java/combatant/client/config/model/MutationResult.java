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
 * Only {@link Outcome#APPLIED} changed state; every other outcome left the value untouched.
 */
public record MutationResult(Outcome outcome, Reason reason, String incidentId) {

    public enum Outcome { APPLIED, UNCHANGED, PROHIBITED, INVALID, FAILED }

    public MutationResult {
        Objects.requireNonNull(outcome, "outcome");
    }

    public static MutationResult applied() { return new MutationResult(Outcome.APPLIED, null, null); }

    public static MutationResult unchanged() { return new MutationResult(Outcome.UNCHANGED, null, null); }

    public static MutationResult prohibited(Reason reason) {
        return new MutationResult(Outcome.PROHIBITED, Objects.requireNonNull(reason), null);
    }

    public static MutationResult invalid(Reason reason) {
        return new MutationResult(Outcome.INVALID, Objects.requireNonNull(reason), null);
    }

    public static MutationResult failed(Reason reason, String incidentId) {
        return new MutationResult(Outcome.FAILED, Objects.requireNonNull(reason), incidentId);
    }

    public boolean isApplied() { return outcome == Outcome.APPLIED; }

    /** True when the request was refused or could not be completed; state is unchanged. */
    public boolean isRejected() { return outcome != Outcome.APPLIED && outcome != Outcome.UNCHANGED; }
}
