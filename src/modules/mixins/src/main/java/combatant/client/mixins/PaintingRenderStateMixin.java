/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IPaintingBackfaceState;
import net.minecraft.client.renderer.entity.state.PaintingRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PaintingRenderState.class)
public abstract class PaintingRenderStateMixin implements IPaintingBackfaceState {
    @Unique private boolean[] combatant$hiddenBackFaces;

    @Override
    public boolean[] combatant$getHiddenBackFaces() {
        return combatant$hiddenBackFaces;
    }

    @Override
    public void combatant$setHiddenBackFaces(boolean[] hiddenBackFaces) {
        combatant$hiddenBackFaces = hiddenBackFaces;
    }
}
