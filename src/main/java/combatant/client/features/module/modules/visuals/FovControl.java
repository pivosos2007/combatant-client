/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

import java.util.LinkedHashMap;

@ModuleInfo(
        id = "fovcontrol",
        displayName = "FovControl",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.fovcontrol.description")
public class FovControl extends Module {
    private static final BooleanGroupValue.Member OPTION_SPRINT = BooleanGroupValue.Member.of("Sprint", false);
    private static final BooleanGroupValue.Member OPTION_SPEED_EFFECTS = BooleanGroupValue.Member.of("Speed effects", false);
    private static final BooleanGroupValue.Member OPTION_SLOWNESS_EFFECTS = BooleanGroupValue.Member.of("Slowness effects", false);
    private static final BooleanGroupValue.Member OPTION_FLYING = BooleanGroupValue.Member.of("Flying", false);
    private static final BooleanGroupValue.Member OPTION_BOW = BooleanGroupValue.Member.of("Bow", false);
    private static final BooleanGroupValue.Member OPTION_SPYGLASS = BooleanGroupValue.Member.of("Spyglass", false);
    private static final BooleanGroupValue.Member OPTION_FLUID = BooleanGroupValue.Member.of("Fluid", false);
    private static final String SETTING_USE_CUSTOM_FOV = "use_custom_fov";
    private static final String SETTING_CUSTOM_FOV = "custom_fov";
    private static final String SETTING_EXPAND_SCALE = "expand_scale";
    private static final String SETTING_SHRINK_SCALE = "shrink_scale";
    private static final String SETTING_DISABLE_FACTORS = "disable_factors";

    @SettingId(SETTING_USE_CUSTOM_FOV) private final BooleanValue useCustomFov =
            new BooleanValue("fovControlUseCustom", false);
    @SettingId(SETTING_CUSTOM_FOV) private final NumberValue<Integer> customFov =
            new NumberValue<Integer>("fovControlCustomFov", 70, 10, 350).visibleWhen(useCustomFov::get);

    @SettingId(SETTING_EXPAND_SCALE) private final NumberValue<Float> expandScale =
            new NumberValue<Float>("fovControlExpandScale", 1.0f, 0.0f, 2.0f);
    @SettingId(SETTING_SHRINK_SCALE) private final NumberValue<Float> shrinkScale =
            new NumberValue<Float>("fovControlShrinkScale", 1.0f, 0.0f, 2.0f);

    @SettingId(SETTING_DISABLE_FACTORS) private final BooleanGroupValue toggles = new BooleanGroupValue("fovControlToggles", List.of(OPTION_SPRINT, OPTION_SPEED_EFFECTS, OPTION_SLOWNESS_EFFECTS, OPTION_FLYING, OPTION_BOW, OPTION_SPYGLASS, OPTION_FLUID));

    public boolean useCustomFov() {
        return isEnabled() && useCustomFov.get();
    }

    public int getCustomFov() {
        return customFov.get();
    }

    public float getExpandScale() {
        return expandScale.get();
    }

    public float getShrinkScale() {
        return shrinkScale.get();
    }

    public boolean disableSprintFov() {
        return isEnabled() && toggles.get(OPTION_SPRINT);
    }

    public boolean disableSpeedFov() {
        return isEnabled() && toggles.get(OPTION_SPEED_EFFECTS);
    }

    public boolean disableSlownessFov() {
        return isEnabled() && toggles.get(OPTION_SLOWNESS_EFFECTS);
    }

    public boolean disableFlyingFov() {
        return isEnabled() && toggles.get(OPTION_FLYING);
    }

    public boolean disableBowFov() {
        return isEnabled() && toggles.get(OPTION_BOW);
    }

    public boolean disableSpyglassFov() {
        return isEnabled() && toggles.get(OPTION_SPYGLASS);
    }

    public boolean disableFluidFov() {
        return isEnabled() && toggles.get(OPTION_FLUID);
    }
}
