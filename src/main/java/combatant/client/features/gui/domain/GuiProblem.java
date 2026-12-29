/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.List;
import java.util.Objects;

/** Typed, presentation-free refusal or failure description. */
public record GuiProblem(String code, List<String> args) {

    public GuiProblem {
        Objects.requireNonNull(code, "code");
        if (code.isBlank()) throw new IllegalArgumentException("Problem code must not be blank");
        args = args == null ? List.of() : List.copyOf(args);
    }

    public static GuiProblem of(String code, Object... args) {
        String[] normalized = new String[args == null ? 0 : args.length];
        for (int i = 0; i < normalized.length; i++) normalized[i] = String.valueOf(args[i]);
        return new GuiProblem(code, List.of(normalized));
    }
}
