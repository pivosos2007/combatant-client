/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import com.fnt.geardiff.GearDiffConfig;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.runtime.RuntimeGate;

import java.util.List;

@ConfigSubsystem(value = "geardiff", settingOwner = "geardiff_config")
public final class GearDiffSettings extends SubsystemConfig {
    public static final GearDiffSettings INSTANCE = new GearDiffSettings();

    private final BooleanValue enabled = bool("enabled", true);
    private final BooleanValue requireShift = bool("requireShift", false);
    private final BooleanValue compareWithEmptySlot = bool("compareWithEmptySlot", true);
    private final BooleanValue showTotals = bool("showTotals", true);
    private final BooleanValue showDamagePerSecond = bool("showDamagePerSecond", true);
    private final BooleanValue showAttackCooldown = bool("showAttackCooldown", true);
    private final BooleanValue showMiningProfile = bool("showMiningProfile", true);
    private final BooleanValue showDefenseProfile = bool("showDefenseProfile", true);
    private final BooleanValue showDurability = bool("showDurability", true);
    private final BooleanValue showEnchantments = bool("showEnchantments", true);
    private final BooleanValue hideUnchanged = bool("hideUnchanged", false);
    private final GearDiffConfig nativeConfig = new GearDiffConfig();

    private GearDiffSettings() { loadConfig(); }

    public static GearDiffSettings get() { return INSTANCE; }

    public GearDiffConfig nativeConfig() {
        nativeConfig.enabled = enabled.get() && RuntimeGate.canRunClientLogic();
        nativeConfig.requireShift = requireShift.get();
        nativeConfig.compareWithEmptySlot = compareWithEmptySlot.get();
        nativeConfig.showTotals = showTotals.get();
        nativeConfig.showDamagePerSecond = showDamagePerSecond.get();
        nativeConfig.showAttackCooldown = showAttackCooldown.get();
        nativeConfig.showMiningProfile = showMiningProfile.get();
        nativeConfig.showDefenseProfile = showDefenseProfile.get();
        nativeConfig.showDurability = showDurability.get();
        nativeConfig.showEnchantments = showEnchantments.get();
        nativeConfig.hideUnchanged = hideUnchanged.get();
        return nativeConfig;
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return settings(SettingDef.bool(enabled), SettingDef.bool(requireShift),
                SettingDef.bool(compareWithEmptySlot), SettingDef.bool(showTotals),
                SettingDef.bool(showDamagePerSecond), SettingDef.bool(showAttackCooldown),
                SettingDef.bool(showMiningProfile), SettingDef.bool(showDefenseProfile),
                SettingDef.bool(showDurability), SettingDef.bool(showEnchantments), SettingDef.bool(hideUnchanged));
    }
}
