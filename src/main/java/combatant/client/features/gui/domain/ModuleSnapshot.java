/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Objects;

/** Current read model of one module. */
public record ModuleSnapshot(ModuleDescriptor descriptor, boolean enabled, boolean available,
                             GuiProblem unavailableReason, boolean shownInModuleList) {

    public ModuleSnapshot(ModuleDescriptor descriptor, boolean enabled, boolean available, GuiProblem unavailableReason) {
        this(descriptor, enabled, available, unavailableReason, true);
    }

    public ModuleSnapshot {
        Objects.requireNonNull(descriptor, "descriptor");
        if (!available && unavailableReason == null) {
            throw new IllegalArgumentException("Unavailable module requires a reason");
        }
    }

    public String id() { return descriptor.id(); }
}
