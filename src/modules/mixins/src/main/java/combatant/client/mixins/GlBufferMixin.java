/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.mixininterface.IGlBufferAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes the GL buffer name without depending on RenderPearl's package-private class. */
@Mixin(targets = "com.mojang.renderpearl.backend.opengl.GlBuffer")
public abstract class GlBufferMixin implements IGlBufferAccess {
    @Shadow
    public abstract int handle();

    @Override
    public int combatant$glBufferHandle() {
        return handle();
    }
}
