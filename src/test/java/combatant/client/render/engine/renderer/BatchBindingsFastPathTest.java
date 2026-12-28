/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

final class BatchBindingsFastPathTest {
    @Test
    void singleAndMultiEntryBindingsPreserveCompatibilitySemantics() {
        GpuTextureView viewA = view();
        GpuTextureView viewB = view();
        GpuSampler samplerA = sampler();
        GpuBuffer buf = buffer(64);
        GpuBufferSlice sliceA = new GpuBufferSlice(buf, 0, 16);
        GpuBufferSlice sliceB = new GpuBufferSlice(buf, 16, 16);

        Renderer3D.BatchBindings empty = Renderer3D.BatchBindings.none();
        Renderer3D.BatchBindings oneSamplerA = empty.withSampler("u_Texture", viewA, samplerA);
        Renderer3D.BatchBindings oneSamplerASame = empty.withSampler("u_Texture", viewA, samplerA);
        Renderer3D.BatchBindings oneSamplerB = empty.withSampler("u_Texture", viewB, samplerA);
        Renderer3D.BatchBindings twoSamplers = oneSamplerA.withSampler("u_Mask", viewB, samplerA);

        assertTrue(oneSamplerA.compatibleWith(oneSamplerASame));
        assertFalse(oneSamplerA.compatibleWith(oneSamplerB));
        assertFalse(oneSamplerA.compatibleWith(empty));
        assertFalse(oneSamplerA.compatibleWith(twoSamplers));

        Renderer3D.BatchBindings oneUniformA = empty.withUniform("U", sliceA);
        Renderer3D.BatchBindings oneUniformASame = empty.withUniform("U", new GpuBufferSlice(buf, 0, 16));
        Renderer3D.BatchBindings oneUniformB = empty.withUniform("U", sliceB);
        Renderer3D.BatchBindings twoUniforms = oneUniformA.withUniform("V", sliceB);

        assertTrue(oneUniformA.compatibleWith(oneUniformASame));
        assertFalse(oneUniformA.compatibleWith(oneUniformB));
        assertFalse(oneUniformA.compatibleWith(twoUniforms));
        assertTrue(oneSamplerA.withUniform("U", sliceA).compatibleWith(oneUniformA.withSampler("u_Texture", viewA, samplerA)));
    }

    private static GpuTextureView view() {
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (p, m, a) -> switch (m.getName()) {
                    case "isClosed" -> false;
                    default -> throw new AssertionError(m);
                });
    }

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class}, (p, m, a) -> switch (m.getName()) {
                    case "isClosed" -> false;
                    default -> throw new AssertionError(m);
                });
    }

    private static GpuBuffer buffer(long size) {
        return (GpuBuffer) Proxy.newProxyInstance(GpuBuffer.class.getClassLoader(),
                new Class<?>[]{GpuBuffer.class}, (p, m, a) -> switch (m.getName()) {
                    case "size" -> size;
                    case "isClosed" -> false;
                    default -> throw new AssertionError(m);
                });
    }
}
