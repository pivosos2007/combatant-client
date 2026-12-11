/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import java.util.Objects;

/**
 * Outcome of applying persisted data.
 * Load enforces hard invariants but never interactive edit restrictions.
 */
public record LoadResult(Status status, Reason reason, String incidentId) {

    public enum Status {
        /** Persisted data replaced the current value. */
        APPLIED,
        /** Persisted data equalled the current value. */
        UNCHANGED,
        /** Persisted data was absent or not applicable to this value. */
        IGNORED,
        /** Persisted intent was kept even though the value cannot honour it right now. */
        PRESERVED_INTENT,
        /** Persisted data violated a hard invariant; the previous valid value is retained. */
        INVALID
    }

    public LoadResult {
        Objects.requireNonNull(status, "status");
    }

    public static LoadResult applied() { return new LoadResult(Status.APPLIED, null, null); }

    public static LoadResult unchanged() { return new LoadResult(Status.UNCHANGED, null, null); }

    public static LoadResult ignored() { return new LoadResult(Status.IGNORED, null, null); }

    public static LoadResult preservedIntent(Reason reason) {
        return new LoadResult(Status.PRESERVED_INTENT, Objects.requireNonNull(reason), null);
    }

    public static LoadResult invalid(Reason reason) {
        return new LoadResult(Status.INVALID, Objects.requireNonNull(reason), null);
    }

    public static LoadResult failed(Reason reason, String incidentId) {
        return new LoadResult(Status.INVALID, Objects.requireNonNull(reason), incidentId);
    }

    public boolean changed() { return status == Status.APPLIED; }
}
