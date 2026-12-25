/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.world.WorldRenderContributions;

@ModuleInfo(
        id = "seeinvisibles",
        displayName = "SeeInvisibles",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.seeinvisibles.description")
public class SeeInvisibles extends Module implements WorldRenderContributions.InvisiblePlayerVisualProvider {

    @SettingId("alpha") private final NumberValue<Integer> alpha = new NumberValue<Integer>("seeInvisiblesAlpha", 110, 0, 255);

    public boolean shouldRenderInvisiblePlayer(LivingEntity entity) {
        return isEnabled() && entity instanceof Player && entity.isInvisible();
    }

    public boolean shouldRenderInvisiblePlayer(EntityType<?> entityType, boolean invisible) {
        return isEnabled() && invisible && entityType == net.minecraft.world.entity.EntityTypes.PLAYER;
    }

    public int getInvisiblePlayerTintArgb() {
        int alphaByte = Math.clamp(alpha.get(), 0, 255);
        return (alphaByte << 24) | 0x00FFFFFF;
    }

    public float getInvisiblePlayerAlpha01() {
        return Math.clamp(alpha.get(), 0, 255) / 255.0f;
    }

    @Override
    public float invisiblePlayerAlpha01() {
        return getInvisiblePlayerAlpha01();
    }

    @Override
    public int invisiblePlayerTintArgb() {
        return getInvisiblePlayerTintArgb();
    }
}
