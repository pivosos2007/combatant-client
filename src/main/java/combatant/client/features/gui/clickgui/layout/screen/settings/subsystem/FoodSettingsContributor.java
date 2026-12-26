/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.subsystem;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import combatant.client.config.subsystem.FoodConfig;

import java.util.List;

public final class FoodSettingsContributor implements MainSettingsContributor {
    @Override public String id() { return "food"; }
    @Override public String titleKey() { return "clickgui.settings.main.food"; }
    @Override public String fallbackTitle() { return "Food"; }
    @Override public String icon() { return "apple"; }
    @Override public int order() { return 250; }
    @Override public SettingOwner owner() { return FoodConfig.get(); }
    @Override public List<SettingDef> settingDefs() { return FoodConfig.get().getSettingDefs(); }
}
