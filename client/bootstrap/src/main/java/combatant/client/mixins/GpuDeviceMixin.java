/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.mojang.renderpearl.frontend.FrontendGpuDevice;
import org.spongepowered.asm.mixin.Mixin;

import combatant.client.mixininterface.IGpuDevice;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;

@Mixin(FrontendGpuDevice.class)
public abstract class GpuDeviceMixin implements IGpuDevice {
    @Override
    public void combatant$pushScissor(int x, int y, int width, int height) {
        GlobalScissorState.push(x, y, width, height);
    }

    @Override
    public void combatant$popScissor() {
        GlobalScissorState.pop();
    }
}
