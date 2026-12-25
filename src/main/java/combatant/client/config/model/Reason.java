/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

import java.util.List;
import java.util.Objects;

/**
 * Typed, presentation-free explanation of a model decision.
 * {@code code} selects the localized text; {@code args} carries the raw facts it renders.
 */
public record Reason(String code, List<Object> args) {

    public Reason {
        Objects.requireNonNull(code, "code");
        if (code.isBlank()) {
            throw new IllegalArgumentException("Reason code must not be blank");
        }
        args = args == null ? List.of() : List.copyOf(args);
    }

    public static Reason of(String code, Object... args) {
        return new Reason(code, args == null ? List.of() : List.of(args));
    }

    @Override
    public String toString() {
        return args.isEmpty() ? code : code + args;
    }
}
