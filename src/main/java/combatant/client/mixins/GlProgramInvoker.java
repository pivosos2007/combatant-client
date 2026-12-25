/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.backend.opengl.GlProgram;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value = GlProgram.class, remap = false)
public interface GlProgramInvoker {
    @Invoker("<init>")
    static GlProgram combatant$create(int programId, String debugLabel) {
        throw new AssertionError();
    }
}
