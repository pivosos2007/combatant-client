/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.appleskin;

import combatant.client.compat.appleskin.FoodExhaustionAccess;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FoodData.class)
public abstract class FoodDataMixin implements FoodExhaustionAccess {
    @Shadow
    private float exhaustionLevel;

    @Override
    public float combatant$getExhaustion() {
        return this.exhaustionLevel;
    }

    @Override
    public void combatant$setExhaustion(float value) {
        this.exhaustionLevel = value;
    }
}
