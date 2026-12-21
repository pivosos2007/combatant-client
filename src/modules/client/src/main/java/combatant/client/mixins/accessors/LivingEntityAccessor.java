/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("attackStrengthTicker")
    void setTicksSinceLastAttack(int ticks);

    @Accessor("noJumpDelay")
    int combatant$getJumpingCooldown();

    @Accessor("noJumpDelay")
    void combatant$setJumpingCooldown(int cooldown);
}


