/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import squeek.appleskin.ModConfig;

import java.util.List;

@ConfigSubsystem(value = "appleskin", settingOwner = "appleskin_config")
public final class AppleSkinConfig extends SubsystemConfig {
    public static final AppleSkinConfig INSTANCE = new AppleSkinConfig();

    private final BooleanValue enabled = bool("enabled", true);
    private final BooleanValue vanillaHud = bool("vanilla_hud", true);
    private final BooleanValue debugInfo = bool("debug_info", true);
    private final BooleanValue showFoodValuesInTooltip = bool("showFoodValuesInTooltip", true);
    private final BooleanValue showFoodValuesInTooltipAlways = bool("showFoodValuesInTooltipAlways", true);
    private final BooleanValue showSaturationHudOverlay = bool("showSaturationHudOverlay", true);
    private final BooleanValue showFoodValuesHudOverlay = bool("showFoodValuesHudOverlay", true);
    private final BooleanValue showFoodValuesHudOverlayWhenOffhand = bool("showFoodValuesHudOverlayWhenOffhand", true);
    private final BooleanValue showFoodExhaustionHudUnderlay = bool("showFoodExhaustionHudUnderlay", true);
    private final BooleanValue showFoodHealthHudOverlay = bool("showFoodHealthHudOverlay", true);
    private final BooleanValue showVanillaAnimationsOverlay = bool("showVanillaAnimationsOverlay", true);
    private final NumberValue<Float> maxHudOverlayFlashAlpha = number("maxHudOverlayFlashAlpha", 0.65f, 0f, 1f);

    private AppleSkinConfig() {
        loadConfig();
    }

    public static AppleSkinConfig get() { return INSTANCE; }
    public boolean enabled() { return enabled.get(); }
    public boolean vanillaHud() { return vanillaHud.get(); }
    public boolean debugInfo() { return debugInfo.get(); }

    public void applyTo(ModConfig target) {
        target.showFoodValuesInTooltip = showFoodValuesInTooltip.get();
        target.showFoodValuesInTooltipAlways = showFoodValuesInTooltipAlways.get();
        target.showSaturationHudOverlay = showSaturationHudOverlay.get();
        target.showFoodValuesHudOverlay = showFoodValuesHudOverlay.get();
        target.showFoodValuesHudOverlayWhenOffhand = showFoodValuesHudOverlayWhenOffhand.get();
        target.showFoodExhaustionHudUnderlay = showFoodExhaustionHudUnderlay.get();
        target.showFoodHealthHudOverlay = showFoodHealthHudOverlay.get();
        target.showVanillaAnimationsOverlay = showVanillaAnimationsOverlay.get();
        float alpha = maxHudOverlayFlashAlpha.get();
        target.maxHudOverlayFlashAlpha = Float.isFinite(alpha) ? Math.clamp(alpha, 0f, 1f) : 0.65f;
    }

    @Override
    protected void afterLoad() {
        if (ModConfig.INSTANCE != null) applyTo(ModConfig.INSTANCE);
    }

    @Override
    protected void beforeSave() {
        if (ModConfig.INSTANCE != null) applyTo(ModConfig.INSTANCE);
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return settings(
                SettingDef.bool(enabled),
                SettingDef.bool(vanillaHud),
                SettingDef.bool(showSaturationHudOverlay),
                SettingDef.bool(showFoodValuesHudOverlay),
                SettingDef.bool(showFoodValuesHudOverlayWhenOffhand),
                SettingDef.bool(showFoodExhaustionHudUnderlay),
                SettingDef.bool(showFoodHealthHudOverlay),
                SettingDef.bool(showVanillaAnimationsOverlay),
                SettingDef.number(maxHudOverlayFlashAlpha),
                SettingDef.bool(showFoodValuesInTooltip),
                SettingDef.bool(showFoodValuesInTooltipAlways),
                SettingDef.bool(debugInfo)
        );
    }
}
