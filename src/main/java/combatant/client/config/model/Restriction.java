/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import combatant.client.runtime.error.FailureBoundary;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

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

    /**
     * Fail-closed dynamic restriction: when {@code blocked} holds, a missing or null reason
     * from {@code refusalSupplier} falls back to {@code value.restricted} instead of permitting.
     */
    static Restriction when(String id, BooleanSupplier blocked, Supplier<Reason> refusalSupplier) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(blocked, "blocked");
        return new Restriction() {
            @Override public String id() { return id; }

            @Override public Reason refuse() {
                if (!blocked.getAsBoolean()) return null;
                if (refusalSupplier == null) return Reason.of("value.restricted", id);
                Reason supplied = refusalSupplier.get();
                return supplied != null ? supplied : Reason.of("value.restricted", id);
            }

            @Override public String toString() { return "Restriction[" + id + "]"; }
        };
    }

    /**
     * A supplied refusal evaluated on every attempt; null means permitted, a missing or null
     * reason falls back to {@code value.restricted}. Exceptions propagate to the value boundary
     * so they are reported with the setting's owner identity.
     */
    static Restriction supplied(String id, Supplier<Reason> refusalSupplier) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(refusalSupplier, "refusalSupplier");
        return new Restriction() {
            @Override public String id() { return id; }

            @Override public Reason refuse() {
                Reason supplied = refusalSupplier.get();
                return supplied != null ? supplied : Reason.of("value.restricted", id);
            }

            @Override public String toString() { return "Restriction.supplied[" + id + "]"; }
        };
    }

    /**
     * Deterministic composition evaluating restrictions in registration order and failing closed
     * if any restriction throws a recoverable runtime exception.
     */
    static Restriction compose(String id, List<Restriction> restrictions) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(restrictions, "restrictions");
        List<Restriction> snapshot = List.copyOf(restrictions);
        return new Restriction() {
            @Override public String id() { return id; }

            @Override public Reason refuse() {
                for (Restriction restriction : snapshot) {
                    if (restriction == null) continue;
                    final Reason reason;
                    try {
                        reason = restriction.refuse();
                    } catch (RuntimeException ex) {
                        FailureBoundary.requireRecoverable(ex);
                        return Reason.of("value.restriction_failed", restriction.id(), "");
                    }
                    if (reason != null) return reason;
                }
                return null;
            }

            @Override public String toString() { return "Restriction.compose[" + id + "]"; }
        };
    }
}
