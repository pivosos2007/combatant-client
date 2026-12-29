/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

final class MeshRendererBindingsTest {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "test/mesh_bindings"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withVertexShader("core/position")
            .withFragmentShader("core/position")
            .build();
    private static final RenderPipelineSpec SPEC =
            RenderPipelineSpec.builder("combatant:test/mesh_bindings").build();

    @Test
    void orderedBindingsReplaceInPlaceIgnoreNullsAndGrow() {
        MeshRenderer.Bindings bindings = new MeshRenderer.Bindings();
        GpuBuffer buffer = buffer();
        GpuBufferSlice first = new GpuBufferSlice(buffer, 0, 16);
        GpuBufferSlice second = new GpuBufferSlice(buffer, 16, 16);
        GpuTextureView firstView = view(16, 16);
        GpuTextureView secondView = view(32, 32);
        GpuSampler firstSampler = sampler();
        GpuSampler secondSampler = sampler();

        bindings.uniform(null, first);
        bindings.uniform("Ignored", null);
        assertEquals(0, bindings.uniformCount());
        bindings.uniform("A", first);
        bindings.uniform("B", second);
        bindings.uniform("A", second);
        assertEquals(2, bindings.uniformCount());
        assertEquals("A", bindings.uniformName(0));
        assertSame(second, bindings.uniformSlice(0));
        assertEquals("B", bindings.uniformName(1));
        assertSame(second, bindings.uniformSlice(1));

        bindings.sampler(null, firstView, firstSampler);
        bindings.sampler("Ignored", null, firstSampler);
        bindings.sampler("Ignored", firstView, null);
        assertEquals(0, bindings.samplerCount());
        bindings.sampler("Texture", firstView, firstSampler);
        bindings.sampler("Light", secondView, secondSampler);
        bindings.sampler("Texture", secondView, secondSampler);
        assertEquals(2, bindings.samplerCount());
        assertEquals("Texture", bindings.samplerName(0));
        assertSame(secondView, bindings.samplerView(0));
        assertSame(secondSampler, bindings.samplerSampler(0));
        assertEquals("Light", bindings.samplerName(1));

        for (int i = 0; i < 6; i++) {
            bindings.uniform("Uniform" + i, new GpuBufferSlice(buffer, i * 16L, 16));
            bindings.sampler("Sampler" + i, view(16, 16), sampler());
        }
        assertEquals(8, bindings.uniformCount());
        assertEquals(8, bindings.samplerCount());
        assertEquals("Uniform5", bindings.uniformName(7));
        assertEquals("Sampler5", bindings.samplerName(7));

        var encoded = RhiDrawCommand.builder("bindings");
        bindings.applyTo(encoded);
        var built = encoded.pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(firstView).build();
        assertEquals(8, built.uniforms.size());
        assertEquals("A", built.uniforms.get(0).name());
        assertSame(second, built.uniforms.get(0).slice());
        assertEquals("Uniform5", built.uniforms.get(7).name());
        assertEquals(8, built.samplers.size());
        assertEquals("Texture", built.samplers.get(0).name());
        assertSame(secondView, built.samplers.get(0).view());
        assertSame(secondSampler, built.samplers.get(0).sampler());
        assertEquals("Sampler5", built.samplers.get(7).name());

        bindings.clear();
        assertEquals(0, bindings.uniformCount());
        assertEquals(0, bindings.samplerCount());
        bindings.uniform("Fresh", first);
        bindings.sampler("Fresh", firstView, firstSampler);
        assertEquals(1, bindings.uniformCount());
        assertEquals("Fresh", bindings.uniformName(0));
        assertEquals(1, bindings.samplerCount());
        assertEquals("Fresh", bindings.samplerName(0));
    }

    private static GpuMeshHandle mesh() {
        return new GpuMeshHandle(buffer(), buffer(), 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT);
    }

    private static GpuTextureView view(int width, int height) {
        GpuTexture texture = (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    case "getFormat" -> GpuFormat.RGBA8_UNORM;
                    case "isClosed" -> false;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "test-texture@" + System.identityHashCode(proxy);
                    default -> throw new AssertionError(method);
                });
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    case "isClosed" -> false;
                    case "baseMipLevel" -> 0;
                    case "mipLevels" -> 1;
                    case "texture" -> texture;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "test-texture-view@" + System.identityHashCode(proxy);
                    default -> throw new AssertionError(method);
                });
    }

    private static GpuBuffer buffer() {
        return (GpuBuffer) Proxy.newProxyInstance(GpuBuffer.class.getClassLoader(),
                new Class<?>[]{GpuBuffer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "size" -> 256L;
                    case "usage" -> 0;
                    case "isClosed" -> false;
                    case "slice" -> new GpuBufferSlice((GpuBuffer) proxy, 0L, 16L);
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "test-buffer@" + System.identityHashCode(proxy);
                    default -> throw new AssertionError(method);
                });
    }

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class}, (proxy, method, args) -> {
                    if (method.getName().equals("isClosed")) return false;
                    if (method.getName().equals("equals")) return proxy == args[0];
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    if (method.getName().equals("toString")) return "test-sampler@" + System.identityHashCode(proxy);
                    throw new AssertionError(method);
                });
    }
}
