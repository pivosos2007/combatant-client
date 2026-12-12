/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.util.Objects;

/**
 * Typed outcome of a configuration or setting mutation attempt.
 */
public record MutationResult(Status status, SettingReason reason, Long incidentId) {

    public enum Status {
        APPLIED,
        UNCHANGED,
        PROHIBITED,
        INVALID,
        FAILED
    }

    public MutationResult {
        Objects.requireNonNull(status, "status");
        if ((status == Status.PROHIBITED || status == Status.INVALID || status == Status.FAILED) && reason == null) {
            throw new IllegalArgumentException("Rejected or failed mutation requires a non-null SettingReason");
        }
    }

    public static MutationResult applied() {
        return new MutationResult(Status.APPLIED, null, null);
    }

    public static MutationResult unchanged() {
        return new MutationResult(Status.UNCHANGED, null, null);
    }

    public static MutationResult prohibited(SettingReason reason) {
        return new MutationResult(Status.PROHIBITED, Objects.requireNonNull(reason, "reason"), null);
    }

    public static MutationResult invalid(SettingReason reason) {
        return new MutationResult(Status.INVALID, Objects.requireNonNull(reason, "reason"), null);
    }

    public static MutationResult failed(SettingReason reason, long incidentId) {
        return new MutationResult(Status.FAILED, Objects.requireNonNull(reason, "reason"), incidentId);
    }

    public boolean isApplied() {
        return status == Status.APPLIED;
    }

    public boolean isAccepted() {
        return status == Status.APPLIED || status == Status.UNCHANGED;
    }

    public boolean isRejected() {
        return status == Status.PROHIBITED || status == Status.INVALID || status == Status.FAILED;
    }

    public boolean hasIncident() {
        return incidentId != null;
    }
}
