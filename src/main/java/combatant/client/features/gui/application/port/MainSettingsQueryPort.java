/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.MainSectionDescriptor;
import java.util.List;

public interface MainSettingsQueryPort {
    List<MainSectionDescriptor> mainSections();
}
