/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.Reason;
import combatant.client.config.model.Restriction;
import combatant.client.config.model.SettingFailure;
import combatant.client.runtime.error.FailureBoundary;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Per-option visibility and interactive edit restrictions for one selection value, evaluated lazily on demand. */
final class OptionRestrictionSet {
    private final ConfigValue<?> owner;
    private final String scope;
    private final Map<String, List<Restriction>> restrictions = new HashMap<>();
    private final Map<String, List<BooleanSupplier>> visibility = new HashMap<>();

    OptionRestrictionSet(ConfigValue<?> owner, String scope) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.scope = Objects.requireNonNull(scope, "scope");
    }

    void add(String optionKey, Restriction restriction) {
        Objects.requireNonNull(optionKey, "optionKey");
        Objects.requireNonNull(restriction, "restriction");
        if (owner.disposed()) throw new IllegalStateException("Value disposed: " + owner.getName());
        List<Restriction> next = new ArrayList<>(restrictions.getOrDefault(optionKey, List.of()));
        next.add(restriction);
        restrictions.put(optionKey, List.copyOf(next));
    }

    void visibleWhen(String optionKey, BooleanSupplier condition) {
        Objects.requireNonNull(optionKey, "optionKey");
        Objects.requireNonNull(condition, "condition");
        if (owner.disposed()) throw new IllegalStateException("Value disposed: " + owner.getName());
        List<BooleanSupplier> next = new ArrayList<>(visibility.getOrDefault(optionKey, List.of()));
        next.add(condition);
        visibility.put(optionKey, List.copyOf(next));
    }

    boolean visible(String optionKey) {
        if (optionKey == null || owner.disposed()) return true;
        List<BooleanSupplier> active = visibility.get(optionKey);
        if (active == null) return true;
        for (BooleanSupplier condition : active) {
            try {
                if (!condition.getAsBoolean()) return false;
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                SettingFailure.report(owner, scope + " visibility", ex);
                return false;
            }
        }
        return true;
    }

    Reason refusal(String optionKey) {
        if (optionKey == null || owner.disposed()) return null;
        List<Restriction> active = restrictions.get(optionKey);
        if (active == null) return null;
        for (Restriction restriction : active) {
            final Reason reason;
            try {
                reason = restriction.refuse();
            } catch (RuntimeException ex) {
                FailureBoundary.requireRecoverable(ex);
                String incident = SettingFailure.report(owner, scope + " restriction " + restriction.id(), ex);
                return Reason.of("value.restriction_failed", optionKey + "." + restriction.id(),
                        incident == null ? "" : incident);
            }
            if (reason != null) return reason;
        }
        return null;
    }
}
