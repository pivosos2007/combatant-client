/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import combatant.client.config.ConfigSingleton;
import combatant.client.compat.geardiff.GearDiffOptions;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.runtime.RuntimeGate;

import java.util.List;

@ConfigSubsystem(value = "geardiff", settingOwner = "geardiff_config")
@ConfigSingleton
public final class GearDiffSettings extends SubsystemConfig {
    public static final GearDiffSettings INSTANCE = new GearDiffSettings();

    private final BooleanValue enabled = bool("enabled", true);
    private final BooleanValue requireShift = bool("requireShift", false);
    private final BooleanValue compareWithEmptySlot = bool("compareWithEmptySlot", true);
    private final BooleanValue showTotals = bool("showTotals", true);
    private final BooleanValue hideUnchanged = bool("hideUnchanged", false);

    private final List<SettingDef> definitions = createSettingDefs();

    private GearDiffSettings() { loadConfig(); }

    public static GearDiffSettings get() { return INSTANCE; }

    /** Settings are read once per tooltip pass so comparisons use one consistent configuration. */
    public GearDiffOptions options() {
        return new GearDiffOptions(
                enabled.get() && RuntimeGate.canRunClientLogic(),
                requireShift.get(),
                compareWithEmptySlot.get(),
                showTotals.get(),
                hideUnchanged.get()
        );
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return definitions;
    }

    private List<SettingDef> createSettingDefs() {
        return settings(SettingDef.bool(enabled),
                SettingDef.bool(requireShift).visibleWhen(enabled::get),
                SettingDef.bool(compareWithEmptySlot).visibleWhen(enabled::get),
                SettingDef.bool(showTotals).visibleWhen(enabled::get),
                SettingDef.bool(hideUnchanged).visibleWhen(enabled::get));
    }
}
