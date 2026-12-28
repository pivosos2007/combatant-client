/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IFrustumIntersectionAccess;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.FrustumIntersection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Frustum.class)
public abstract class FrustumMixin implements IFrustumIntersectionAccess {
    @Final
    @Shadow
    private FrustumIntersection intersection;

    @Override
    public FrustumIntersection combatant$frustumIntersection() {
        return intersection;
    }
}
