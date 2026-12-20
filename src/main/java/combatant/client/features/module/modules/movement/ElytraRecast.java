/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.player.ElytraRecastUtil;
import net.minecraft.client.Minecraft;

@ModuleInfo(id = "elytrarecast", displayName = "ElytraRecast",
        category = ModuleCategory.MOVEMENT, subcategory = ModuleSubcategory.BASIC,
        description = "module.elytrarecast.description")
public final class ElytraRecast extends Module {
    private final EnumValue<ElytraRecastUtil.Mode> mode = enumSetting("recast_mode", "recast_mode",
            ElytraRecastUtil.Mode.NORMAL, ElytraRecastUtil.Mode.values());
    private final BooleanValue autoJump = bool("recast_auto_jump", false);
    private final BooleanValue autoWalk = bool("recast_auto_walk", false);
    private final NumberValue<Integer> delay = num("recast_delay", 0, 0, 5);

    @Override
    public void onTick() {
        ElytraRecastUtil.INSTANCE.request(this, Minecraft.getInstance().player, mode.get(),
                !autoJump.get(), autoWalk.get(), delay.get());
    }

    @EventHandler(priority = -1000)
    private void onMovementInput(MovementInputEvent event) {
        ElytraRecastUtil.INSTANCE.handleMovementInput(this, event);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        ElytraRecastUtil.INSTANCE.reset(this);
    }

    @Override
    public void onDisable() {
        ElytraRecastUtil.INSTANCE.reset(this);
    }
}
