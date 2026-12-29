/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.settings;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import java.util.List;

/** Extension SPI for one Main Settings section owner. */
public interface MainSettingsContributor {
    String id();
    String titleKey();
    String fallbackTitle();
    String icon();
    int order();
    SettingOwner owner();
    List<SettingDef> settingDefs();
    default boolean available() { return true; }
}
