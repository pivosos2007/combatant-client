/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IVisibilityLivingAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LivingEntity.class)
public abstract class LivingEntityVisibilityMixin implements IVisibilityLivingAccess {
    @Shadow
    protected abstract void tickEffects();

    @Override
    public void combatant$tickEffectsForCulledEntity() {
        tickEffects();
    }
}
