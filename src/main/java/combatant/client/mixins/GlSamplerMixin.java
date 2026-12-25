/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IGlSamplerAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes the GL sampler name without depending on RenderPearl's package-private class. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlSampler")
public abstract class GlSamplerMixin implements IGlSamplerAccess {
    @Shadow
    public abstract int getId();

    @Override
    public int combatant$glSamplerId() {
        return getId();
    }
}
