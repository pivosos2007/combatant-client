/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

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
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.render.engine.rhi.scissor.DrawScissor;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

final class RhiDrawCommandBuilderTest {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("combatant", "test/draw_builder"))
            .withVertexBinding(0, DefaultVertexFormat.POSITION)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withVertexShader("core/position")
            .withFragmentShader("core/position")
            .build();
    private static final RenderPipelineSpec SPEC = RenderPipelineSpec.builder("combatant:test/draw_builder").build();

    @Test
    void singleColorAttachmentBuildsImmutablyWithClearState() {
        var view = view(320, 180);
        var command = RhiDrawCommand.builder("single")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .clearColor(0x80112233).colorAttachment(view).build();

        assertEquals(1, command.colorAttachments.size());
        assertSame(view, command.colorAttachment);
        assertSame(view, command.colorAttachments.getFirst().view());
        assertFalse(command.colorAttachments.getFirst().isUnused());
        assertEquals(OptionalInt.of(0x80112233), command.clearColor);
        assertEquals(OptionalInt.of(0x80112233), command.colorAttachments.getFirst().clearColor());
        assertThrows(UnsupportedOperationException.class,
                () -> command.colorAttachments.add(RhiColorAttachment.unused()));

        var loadOnly = RhiDrawCommand.builder("load")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(view).build();
        assertEquals(OptionalInt.empty(), loadOnly.clearColor);
        assertEquals(OptionalInt.empty(), loadOnly.colorAttachments.getFirst().clearColor());
    }

    @Test
    void multiTargetSlotsPreserveOrderUnusedClearsAndValidation() {
        var primary = view(320, 180);
        var second = view(320, 180);
        var third = view(320, 180);
        var mismatched = view(640, 360);

        var command = RhiDrawCommand.builder("mrt")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(2, third)
                .colorAttachment(0, primary)
                .unusedColorAttachment(1)
                .clearColor(0, 0xFF112233)
                .clearColor(2, 0x80445566)
                .build();

        assertEquals(3, command.colorAttachments.size());
        assertSame(primary, command.colorAttachments.get(0).view());
        assertEquals(OptionalInt.of(0xFF112233), command.colorAttachments.get(0).clearColor());
        assertTrue(command.colorAttachments.get(1).isUnused());
        assertEquals(OptionalInt.empty(), command.colorAttachments.get(1).clearColor());
        assertSame(third, command.colorAttachments.get(2).view());
        assertEquals(OptionalInt.of(0x80445566), command.colorAttachments.get(2).clearColor());
        assertThrows(UnsupportedOperationException.class,
                () -> command.colorAttachments.set(0, RhiColorAttachment.unused()));

        var reset = RhiDrawCommand.builder("reset")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .clearColor(1, 0xFF010203)
                .unusedColorAttachment(1)
                .colorAttachment(0, primary)
                .colorAttachment(1, second)
                .build();
        assertSame(second, reset.colorAttachments.get(1).view());
        assertEquals(OptionalInt.empty(), reset.colorAttachments.get(1).clearColor());

        assertThrows(IllegalStateException.class, () -> RhiDrawCommand.builder("dimensions")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(primary).colorAttachment(1, mismatched).build());
        assertThrows(IllegalStateException.class, () -> RhiDrawCommand.builder("unused-clear")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(primary).unusedColorAttachment(1).clearColor(1, 0xFF112233).build());
        assertThrows(IllegalStateException.class, () -> RhiDrawCommand.builder("no-primary")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh()).build());
        assertThrows(IllegalArgumentException.class, () -> RhiDrawCommand.builder("bad-index")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(-1, primary).build());
    }

    @Test
    void resetReusesBuilderAndKeepsBuiltCommandsImmutable() {
        var primary = view(320, 180);
        var secondary = view(320, 180);
        var texture = view(32, 32);
        var sampler = sampler();
        var firstSlice = new GpuBufferSlice(buffer(), 0, 16);
        var secondSlice = new GpuBufferSlice(buffer(), 16, 16);
        var transform = new Matrix4f().translation(1f, 2f, 3f);
        var scissor = new DrawScissor(5, 6, 70, 80);
        var builder = RhiDrawCommand.builder("first")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(primary).colorAttachment(1, secondary)
                .clearColor(0, 0xFF112233)
                .uniform("First", firstSlice)
                .sampler("Texture", texture, sampler)
                .instanceCount(3).transform(transform).lineWidth(2f)
                .uiUnderlayReplay(true).scissor(scissor);
        var first = builder.build();

        var second = builder.reset("second")
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(primary)
                .uniform("Second", secondSlice)
                .build();

        assertEquals("second", second.label);
        assertEquals(1, second.colorAttachments.size());
        assertSame(primary, second.colorAttachment);
        assertEquals(OptionalInt.empty(), second.clearColor);
        assertEquals(1, second.uniforms.size());
        assertEquals("Second", second.uniforms.getFirst().name());
        assertSame(secondSlice, second.uniforms.getFirst().slice());
        assertTrue(second.samplers.isEmpty());
        assertEquals(1, second.instanceCount);
        assertEquals(1.0f, second.lineWidth, 0f);
        assertNull(second.transform);
        assertNull(second.scissor);
        assertFalse(second.uiUnderlayReplay);

        assertEquals("first", first.label);
        assertEquals(2, first.colorAttachments.size());
        assertSame(secondary, first.colorAttachments.get(1).view());
        assertEquals(OptionalInt.of(0xFF112233), first.clearColor);
        assertEquals("First", first.uniforms.getFirst().name());
        assertSame(firstSlice, first.uniforms.getFirst().slice());
        assertEquals("Texture", first.samplers.getFirst().name());
        assertSame(sampler, first.samplers.getFirst().sampler());
        assertEquals(3, first.instanceCount);
        assertEquals(2.0f, first.lineWidth, 0f);
        assertEquals(transform, first.transform);
        assertSame(scissor, first.scissor);
        assertTrue(first.uiUnderlayReplay);

        var resetDefaultLabel = builder.reset(null)
                .pipeline(PIPELINE).pipelineSpec(SPEC).mesh(mesh())
                .colorAttachment(primary).build();
        assertEquals("combatant-draw", resetDefaultLabel.label);
        assertTrue(resetDefaultLabel.uniforms.isEmpty());
        assertTrue(resetDefaultLabel.samplers.isEmpty());
        assertTrue(resetDefaultLabel.colorAttachments.size() == 1);
        assertEquals(OptionalInt.empty(), resetDefaultLabel.clearColor);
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

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class}, (proxy, method, args) -> {
                    if (method.getName().equals("isClosed")) return false;
                    if (method.getName().equals("equals")) return proxy == args[0];
                    if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    throw new AssertionError(method);
                });
    }

    private static GpuBuffer buffer() {
        return (GpuBuffer) Proxy.newProxyInstance(GpuBuffer.class.getClassLoader(),
                new Class<?>[]{GpuBuffer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "size" -> 128L;
                    case "usage" -> 0;
                    case "isClosed" -> false;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "test-buffer@" + System.identityHashCode(proxy);
                    default -> throw new AssertionError(method);
                });
    }
}
