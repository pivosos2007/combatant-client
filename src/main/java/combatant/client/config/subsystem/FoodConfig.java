/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import combatant.client.config.ConfigSingleton;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;

import java.util.List;

@ConfigSubsystem(value = "food", legacySubsystems = "appleskin", settingOwner = "appleskin_config")
@ConfigSingleton
public final class FoodConfig extends SubsystemConfig {
    public static final FoodConfig INSTANCE = new FoodConfig();

    private final BooleanValue enabled = bool("enabled", true);
    private final BooleanValue showSaturationHudOverlay = bool("showSaturationHudOverlay", true);
    private final BooleanValue showFoodValuesHudOverlay = bool("showFoodValuesHudOverlay", true);
    private final BooleanValue showFoodExhaustionHudUnderlay = bool("showFoodExhaustionHudUnderlay", true);
    private final BooleanValue showFoodHealthHudOverlay = bool("showFoodHealthHudOverlay", true);
    private final BooleanValue showFoodValuesInTooltip = bool("showFoodValuesInTooltip", true);

    private final List<SettingDef> definitions = createSettingDefs();

    private FoodConfig() {
        loadConfig();
    }

    public static FoodConfig get() { return INSTANCE; }

    public boolean enabled() { return enabled.get(); }
    public boolean showSaturationHudOverlay() { return showSaturationHudOverlay.get(); }
    public boolean showFoodValuesHudOverlay() { return showFoodValuesHudOverlay.get(); }
    public boolean showFoodExhaustionHudUnderlay() { return showFoodExhaustionHudUnderlay.get(); }
    public boolean showFoodHealthHudOverlay() { return showFoodHealthHudOverlay.get(); }
    public boolean showFoodValuesInTooltip() { return showFoodValuesInTooltip.get(); }

    @Override
    public List<SettingDef> getSettingDefs() {
        return definitions;
    }

    private List<SettingDef> createSettingDefs() {
        return settings(
                SettingDef.bool(enabled),
                SettingDef.bool(showSaturationHudOverlay).visibleWhen(enabled::get),
                SettingDef.bool(showFoodValuesHudOverlay).visibleWhen(enabled::get),
                SettingDef.bool(showFoodExhaustionHudUnderlay).visibleWhen(enabled::get),
                SettingDef.bool(showFoodHealthHudOverlay).visibleWhen(enabled::get),
                SettingDef.bool(showFoodValuesInTooltip).visibleWhen(enabled::get)
        );
    }
}
