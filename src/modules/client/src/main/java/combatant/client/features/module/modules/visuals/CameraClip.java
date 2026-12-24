/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;

@ModuleInfo(
        id = "cameraclip",
        displayName = "CameraClip",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.cameraclip.description")
public final class CameraClip extends Module {

    @SettingId("distance_multiplier") private final NumberValue<Double> distanceMultiplier =
            new NumberValue<Double>("cameraClipDistanceMultiplier", 1.0, 0.1, 5.0);

    @SettingId("back_offset") private final NumberValue<Double> backOffset =
            new NumberValue<Double>("cameraClipBackOffset", 0.0, -10.0, 10.0);

    @SettingId("right_offset") private final NumberValue<Double> rightOffset =
            new NumberValue<Double>("cameraClipRightOffset", 0.0, -10.0, 10.0);

    @SettingId("up_offset") private final NumberValue<Double> upOffset =
            new NumberValue<Double>("cameraClipUpOffset", 0.0, -10.0, 10.0);

    public double getDistanceMultiplier() {
        return isEnabled() ? distanceMultiplier.get() : 1.0;
    }

    public double getBackOffset() {
        return isEnabled() ? backOffset.get() : 0.0;
    }

    public double getRightOffset() {
        return isEnabled() ? rightOffset.get() : 0.0;
    }

    public double getUpOffset() {
        return isEnabled() ? upOffset.get() : 0.0;
    }

    public float distanceMultiplier() {
        return (float) getDistanceMultiplier();
    }

    public float backOffset() {
        return (float) getBackOffset();
    }

    public float rightOffset() {
        return (float) getRightOffset();
    }

    public float upOffset() {
        return (float) getUpOffset();
    }
}
