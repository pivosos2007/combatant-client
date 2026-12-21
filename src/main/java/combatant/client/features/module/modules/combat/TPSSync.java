/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingId;
import net.minecraft.client.Minecraft;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.player.NetworkStatsUtil;

@ModuleInfo(
        id = "tpssync",
        displayName = "TPSSync",
        category = ModuleCategory.COMBAT, subcategory = ModuleSubcategory.LEGIT,
        description = "module.tpssync.description")
public class TPSSync extends Module {

    private static final String SETTING_START_TPS = "start_tps";
    private final Minecraft mc = Minecraft.getInstance();
    @SettingId(SETTING_START_TPS) private final NumberValue<Float> startTps =
            new NumberValue<Float>("tpssync_start_tps", 19.0f, 1.0f, 20.0f);
    @SettingId("min_scale") private final NumberValue<Float> minScale =
            new NumberValue<Float>("tpssync_min_scale", 0.1f, 0.05f, 1.0f);

    /** Server ticks elapsed during one client tick. */
    public float getServerTickDelta() {
        if (!isEnabled()) return 1.0f;
        if (mc == null || mc.level == null) return 1.0f;

        float tps = NetworkStatsUtil.getTps(mc);
        if (tps >= startTps.get()) return 1.0f;

        return Math.max(minScale.get(), Math.max(0.0f, tps / 20.0f));
    }
}
