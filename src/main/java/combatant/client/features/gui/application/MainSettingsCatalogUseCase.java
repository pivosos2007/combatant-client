/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.MainSettingsQueryPort;
import combatant.client.features.gui.domain.MainSectionDescriptor;
import java.util.List;
import java.util.Objects;

public final class MainSettingsCatalogUseCase {
    private final MainSettingsQueryPort port;
    public MainSettingsCatalogUseCase(MainSettingsQueryPort port) { this.port = Objects.requireNonNull(port, "port"); }
    public List<MainSectionDescriptor> sections() { return List.copyOf(port.mainSections()); }
}
