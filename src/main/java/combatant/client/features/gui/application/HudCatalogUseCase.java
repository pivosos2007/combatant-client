/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.HudQueryPort;
import combatant.client.features.gui.domain.hud.HudElementSnapshot;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class HudCatalogUseCase {
    private final HudQueryPort port;
    public HudCatalogUseCase(HudQueryPort port) { this.port = Objects.requireNonNull(port, "port"); }
    public long revision() { return port.revision(); }
    public List<HudElementSnapshot> elements() { return List.copyOf(port.elements()); }
    public Optional<HudElementSnapshot> element(String id) {
        if (id == null || id.isBlank()) return Optional.empty();
        return port.element(id.trim());
    }
}
