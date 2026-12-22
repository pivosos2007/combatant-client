/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;
import combatant.client.mixininterface.IGlBackendInfo;
import combatant.client.mixins.accessors.FrontendGpuDeviceAccessor;

/**
 * Resolves the OpenGL backend interface of the currently installed Minecraft GPU device, if present.
 */
public enum GlBackendAccess {
    ;

    public static @Nullable GpuDeviceBackend currentBackend() {
        GpuDevice device = RenderSystem.tryGetDevice();
        if (!(device instanceof FrontendGpuDeviceAccessor accessor)) return null;
        return accessor.combatant$getBackend();
    }

    public static @Nullable IGlBackendInfo current() {
        GpuDeviceBackend backend = currentBackend();
        return backend instanceof IGlBackendInfo glBackend ? glBackend : null;
    }
}
