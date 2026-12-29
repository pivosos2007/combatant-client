/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.hud;

import combatant.client.features.gui.domain.GuiProblem;

import java.util.Objects;

/** Current read model of one HUD element. */
public record HudElementSnapshot(HudElementDescriptor descriptor, boolean enabled, boolean available,
                                 GuiProblem unavailableReason, HudLayout layout) {
    public HudElementSnapshot {
        Objects.requireNonNull(descriptor, "descriptor");
        if (!available && unavailableReason == null) {
            throw new IllegalArgumentException("Unavailable HUD element requires a reason");
        }
        Objects.requireNonNull(layout, "layout");
    }
    public String id() { return descriptor.id(); }
}
