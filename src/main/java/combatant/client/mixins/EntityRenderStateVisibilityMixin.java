/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IVisibilityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
public class EntityRenderStateVisibilityMixin implements IVisibilityRenderState {
    @Unique private boolean combatant$primaryViewCulled;

    @Override
    public boolean combatant$isPrimaryViewCulled() {
        return combatant$primaryViewCulled;
    }

    @Override
    public void combatant$setPrimaryViewCulled(boolean culled) {
        combatant$primaryViewCulled = culled;
    }
}
