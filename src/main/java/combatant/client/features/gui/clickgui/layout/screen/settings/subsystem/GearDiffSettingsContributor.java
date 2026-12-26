/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.subsystem;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingOwner;
import combatant.client.config.subsystem.GearDiffSettings;

import java.util.List;

public final class GearDiffSettingsContributor implements MainSettingsContributor {
    @Override public String id() { return "geardiff"; }
    @Override public String titleKey() { return "clickgui.settings.main.geardiff"; }
    @Override public String fallbackTitle() { return "Gear / GearDiff"; }
    @Override public String icon() { return "swords"; }
    @Override public int order() { return 260; }
    @Override public SettingOwner owner() { return GearDiffSettings.get(); }
    @Override public List<SettingDef> settingDefs() { return GearDiffSettings.get().getSettingDefs(); }
}
