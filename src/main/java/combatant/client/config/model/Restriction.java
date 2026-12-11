/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * A typed reason an interactive mutation may be refused.
 * Restrictions are evaluated on every attempt; they never mutate state.
 */
public interface Restriction {

    /** Stable identity used in diagnostics; null reason means the mutation is permitted. */
    String id();

    Reason refuse();

    static Restriction when(String id, BooleanSupplier blocked, Reason refusal) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(blocked, "blocked");
        Objects.requireNonNull(refusal, "refusal");
        return new Restriction() {
            @Override public String id() { return id; }

            @Override public Reason refuse() { return blocked.getAsBoolean() ? refusal : null; }

            @Override public String toString() { return "Restriction[" + id + "]"; }
        };
    }
}
