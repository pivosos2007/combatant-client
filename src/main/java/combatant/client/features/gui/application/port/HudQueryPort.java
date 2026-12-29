/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.hud.HudElementSnapshot;
import java.util.List;
import java.util.Optional;

public interface HudQueryPort {
    long revision();
    List<HudElementSnapshot> elements();
    Optional<HudElementSnapshot> element(String id);
}
