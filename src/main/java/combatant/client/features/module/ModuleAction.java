/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.values.ActionBind;

import java.util.Objects;

/** A named action row declared by a module. Presentation resolves its label and key row from this identity. */
public record ModuleAction(String id, ActionBind bind) {
    public ModuleAction {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Blank action id");
        Objects.requireNonNull(bind, "bind");
    }
}
