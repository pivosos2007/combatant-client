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
import com.mojang.blaze3d.vertex.PoseStack;

@ModuleInfo(id = "lowfire", displayName = "LowFire", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.lowfire.description")
public final class LowFire extends Module {
    @SettingId("lowering") private final NumberValue<Float> lowering = new NumberValue<>("lowFireLowering", 0.35f, 0f, 0.5f);

    public float lowering() {
        return isEnabled() ? lowering.get() : 0f;
    }

    public static void submitLowered(PoseStack matrices, float offset, Runnable submit) {
        matrices.pushPose();
        try {
            matrices.translate(0f, -offset, 0f);
            submit.run();
        } finally {
            matrices.popPose();
        }
    }
}
