/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.subsystem;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import combatant.client.config.subsystem.AppleSkinConfig;

import java.util.List;

public final class AppleSkinSettingsContributor implements MainSettingsContributor {
    @Override public String id() { return "appleskin"; }
    @Override public String titleKey() { return "clickgui.settings.main.appleskin"; }
    @Override public String fallbackTitle() { return "Food / AppleSkin"; }
    @Override public String icon() { return "apple"; }
    @Override public int order() { return 250; }
    @Override public SettingOwner owner() { return AppleSkinConfig.get(); }
    @Override public List<SettingDef> settingDefs() { return AppleSkinConfig.get().getSettingDefs(); }
}
