/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.backend.opengl.FrameBufferCache;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;

/** Constructs RenderPearl 26.4's package-private GL texture wrapper for caller-allocated MSAA names. */
public final class GlTextureFactory {
    private static final Constructor<?> CONSTRUCTOR = resolveConstructor();

    private GlTextureFactory() {}

    private static Constructor<?> resolveConstructor() {
        try {
            Class<?> textureClass = Class.forName("com.mojang.renderpearl.backend.opengl.GlTexture");
            for (Constructor<?> constructor : textureClass.getDeclaredConstructors()) {
                if (constructor.getParameterCount() == 10) {
                    constructor.setAccessible(true);
                    return constructor;
                }
            }
            throw new ExceptionInInitializerError("RenderPearl GL texture constructor is unavailable");
        } catch (ClassNotFoundException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    public static GpuTexture create(GpuDeviceBackend device,
                                    int usage,
                                    String label,
                                    GpuFormat format,
                                    int width,
                                    int height,
                                    int depthOrLayers,
                                    int mipLevels,
                                    int glId,
                                    FrameBufferCache frameBufferCache) {
        if (device == null) throw new IllegalArgumentException("device");
        try {
            return (GpuTexture) CONSTRUCTOR.newInstance(device, usage, label, format, width, height,
                    depthOrLayers, mipLevels, glId, frameBufferCache);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("RenderPearl GL texture creation failed", cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("RenderPearl GL texture constructor is unavailable", failure);
        }
    }
}
