/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiColorAttachment;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import combatant.client.render.engine.rhi.RhiUniformBinding;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.pipeline.PipelineMetadata;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.scissor.RhiScissorPlan;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

final class RhiBackendSupportTest {
    @Test
    void passAttachmentPlanValidatesExtentsAndBuildsSharedDescriptor() {
        var first = view(320, 180, GpuFormat.RGBA8_UNORM);
        var second = view(320, 180, GpuFormat.RGBA8_UNORM);
        var depth = view(320, 180, GpuFormat.D32_FLOAT);
        var plan = RhiPassAttachmentPlan.validate("test",
                List.of(new RhiColorAttachment(first, OptionalInt.of(0x80FF8000)),
                        RhiColorAttachment.unused(),
                        RhiColorAttachment.load(second)),
                depth, OptionalDouble.of(1.0));
        assertEquals(320, plan.width());
        assertEquals(180, plan.height());

        RenderPassDescriptor descriptor = plan.build(() -> "test");
        RenderPassLayout.Subpass subpass = descriptor.layout().subpass(0);
        assertEquals(3, subpass.colorAttachments().size());
        assertEquals(RenderPassLayout.ATTACHMENT_UNUSED, subpass.colorAttachments().getByte(1));
        assertEquals(3, descriptor.attachments().size());
        assertSame(depth, descriptor.attachments().get(subpass.depthStencilAttachment()).textureView());
        assertEquals(320, descriptor.renderArea().width());
        assertEquals(180, descriptor.renderArea().height());

        Optional<Vector4fc> clear = RhiPassAttachmentPlan.clearColor(OptionalInt.of(0x80FF8000));
        assertTrue(clear.isPresent());
        assertEquals(1.0f, clear.get().x());
        assertEquals(0.5f, clear.get().y(), 0.01f);
        assertEquals(0.0f, clear.get().z());
        assertEquals(0.5f, clear.get().w(), 0.01f);
        assertEquals(Optional.empty(), RhiPassAttachmentPlan.clearColor(OptionalInt.empty()));

        assertThrows(IllegalArgumentException.class, () -> RhiPassAttachmentPlan.validate("size",
                List.of(RhiColorAttachment.load(first), RhiColorAttachment.load(view(160, 180, GpuFormat.RGBA8_UNORM))),
                null, OptionalDouble.empty()));
        assertThrows(IllegalArgumentException.class, () -> RhiPassAttachmentPlan.validate("depth",
                List.of(RhiColorAttachment.load(first)), view(320, 90, GpuFormat.D32_FLOAT), OptionalDouble.empty()));
        assertThrows(IllegalArgumentException.class, () -> RhiPassAttachmentPlan.validate("empty",
                List.of(RhiColorAttachment.unused()), null, OptionalDouble.empty()));
        assertThrows(IllegalArgumentException.class, () -> RhiPassAttachmentPlan.validate("null",
                null, null, OptionalDouble.empty()));
        assertThrows(IllegalArgumentException.class, () -> RhiPassAttachmentPlan.validate("nullSlot",
                Arrays.asList((RhiColorAttachment) null), null, OptionalDouble.empty()));
    }

    @Test
    void passBindingCacheSuppressesDuplicateBindingsAndInvalidates() {
        var calls = new ArrayList<String>();
        RenderPass pass = pass(calls);
        var cache = new RhiPassBindingCache();
        GpuBuffer buffer = buffer(64);
        var slice = new GpuBufferSlice(buffer, 0, 16);
        assertTrue(cache.bindUniform(pass, "MeshData", slice));
        assertFalse(cache.bindUniform(pass, "MeshData", new GpuBufferSlice(buffer, 0, 16)));
        assertTrue(cache.bindUniform(pass, "MeshData", new GpuBufferSlice(buffer, 0, 32)));

        var view = view(16, 16, GpuFormat.RGBA8_UNORM);
        var sampler = sampler();
        var binding = new RhiSamplerBinding("Texture", view, sampler);
        assertTrue(cache.bindSampler(pass, binding));
        assertFalse(cache.bindSampler(pass, binding));
        assertTrue(cache.bindSampler(pass, new RhiSamplerBinding("Texture", view, sampler())));
        assertEquals(2, calls.stream().filter("setUniform:string"::equals).count());

        GpuBuffer vertex = buffer(128);
        GpuBuffer index = buffer(128);
        GpuMeshHandle mesh = new GpuMeshHandle(vertex, index, 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT);
        cache.bindMesh(pass, mesh);
        cache.bindMesh(pass, mesh);
        assertEquals(1, calls.stream().filter("setVertexBuffer:0"::equals).count());
        assertEquals(1, calls.stream().filter("setIndexBuffer"::equals).count());
        cache.bindMesh(pass, new GpuMeshHandle(vertex, buffer(128), 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT));
        assertEquals(2, calls.stream().filter("setIndexBuffer"::equals).count());

        cache.invalidate();
        assertTrue(cache.bindUniform(pass, "MeshData", slice));
    }

    @Test
    void scissorPlanClipsAndRestoresGlobalClip() {
        var calls = new ArrayList<String>();
        RenderPass pass = pass(calls);
        GlobalScissorState.resetForNewFrame();
        RhiScissorPlan plan = new RhiScissorPlan(new NativeDrawScissor(10, 20, 300, 100), 200, 100);
        NativeDrawScissor clipped = plan.effective();
        assertEquals(new NativeDrawScissor(10, 20, 190, 80), clipped);
        plan.apply(pass, clipped);
        assertEquals("enableScissor:10,0,190,80", calls.getLast());
        plan.restore(pass);
        assertEquals("disableScissor", calls.getLast());

        GlobalScissorState.push(5, 6, 40, 30);
        calls.clear();
        plan.restore(pass);
        assertEquals("enableScissor:5,6,40,30", calls.getLast());
        GlobalScissorState.resetForNewFrame();
        assertNull(new RhiScissorPlan(null, 200, 100).effective());
        assertTrue(new RhiScissorPlan(new NativeDrawScissor(400, 0, 10, 10), 200, 100).effective().empty());
    }

    @Test
    void drawBatchAndBindingPlansShareBackendDecisions() {
        assertTrue(RhiDrawBatchPlanner.drawable(new GpuMeshHandle(buffer(128), buffer(128), 0L, 16, 4, 0,
                0, 1, 4, IndexType.INT, MeshOwnership.PERSISTENT)));
        assertFalse(RhiDrawBatchPlanner.drawable(null));
        var emptyMesh = new GpuMeshHandle(buffer(128), buffer(128), 0L, 0, 0, 0,
                0, 0, 0, IndexType.INT, MeshOwnership.PERSISTENT);
        assertFalse(RhiDrawBatchPlanner.drawable(emptyMesh));
        var drawableMesh = new GpuMeshHandle(buffer(128), buffer(128), 0L, 16, 4, 0,
                0, 1, 4, IndexType.INT, MeshOwnership.PERSISTENT);
        var colorView = view(16, 16, GpuFormat.RGBA8_UNORM);
        var firstColors = List.of(RhiColorAttachment.load(colorView));
        var nextColors = List.of(RhiColorAttachment.load(colorView));
        assertTrue(RhiDrawBatchPlanner.sharesRenderPass(firstColors, null, drawableMesh,
                nextColors, null, false));
        assertFalse(RhiDrawBatchPlanner.sharesRenderPass(firstColors, null, emptyMesh,
                nextColors, null, false));
        assertFalse(RhiDrawBatchPlanner.sharesRenderPass(firstColors, null, drawableMesh,
                List.of(RhiColorAttachment.clear(colorView, 1)), null, false));
        assertFalse(RhiDrawBatchPlanner.sharesRenderPass(firstColors, null, drawableMesh,
                nextColors, null, true));

        var key = new RhiDrawBatchPlanner.MultiDrawKey(null, null, null, IndexType.INT, 1f,
                null, null, List.of(), List.of(), 1, 3);
        assertTrue(key.multiDrawCandidate());
        assertTrue(key.compatibleWith(new RhiDrawBatchPlanner.MultiDrawKey(null, null, null, IndexType.INT,
                1f, null, null, List.of(), List.of(), 1, 3)));
        assertFalse(key.compatibleWith(new RhiDrawBatchPlanner.MultiDrawKey(null, null, null, IndexType.INT,
                2f, null, null, List.of(), List.of(), 1, 3)));
        assertFalse(new RhiDrawBatchPlanner.MultiDrawKey(null, null, null, IndexType.INT, 1f,
                null, null, List.of(), List.of(), 2, 3).multiDrawCandidate());

        var metadata = PipelineMetadata.builder(PipelineDomain.UNKNOWN)
                .requiredUniform("MeshData").requiredUniform("UIBatch").requiredUniform("DynamicTransforms").build();
        RhiDrawBindingPlan plan = RhiDrawBindingPlan.resolve(metadata, null, false, false, null);
        assertEquals(new RhiDrawBindingPlan(true, true, false), plan);
        assertTrue(RhiDrawBindingPlan.resolve(metadata, null, true, false, null).meshData());
        assertFalse(RhiDrawBindingPlan.resolve(metadata, null, true, false, null).uiBatch());
        assertTrue(RhiDrawBindingPlan.resolve(null, null, false, false, null).equals(
                new RhiDrawBindingPlan(false, false, false)));

        int mask = RhiDrawBindingPlan.resolveMask(metadata, null, false, false, null);
        assertEquals(RhiDrawBindingPlan.MESH_DATA | RhiDrawBindingPlan.UI_BATCH, mask);
        assertEquals(RhiDrawBindingPlan.MESH_DATA,
                RhiDrawBindingPlan.resolveMask(metadata, null, true, false, null));
        assertEquals(0, RhiDrawBindingPlan.resolveMask(null, null, false, false, null));

        var transformA = new org.joml.Matrix4f().identity();
        var transformB = new org.joml.Matrix4f().translation(1f, 0f, 0f);
        var scissor = new NativeDrawScissor(0, 0, 10, 10);
        var uniform = new RhiUniformBinding("U", new GpuBufferSlice(buffer(64), 0, 16));
        var uniformSame = new RhiUniformBinding("U", new GpuBufferSlice(uniform.slice().buffer(), 0, 16));
        var sampler = new RhiSamplerBinding("T", colorView, sampler());
        assertTrue(RhiDrawBatchPlanner.canMultiDrawTogether(
                drawableMesh, null, 1f, transformA, scissor, List.of(uniform), List.of(sampler), 1,
                drawableMesh, null, 1f, new org.joml.Matrix4f(transformA), scissor, List.of(uniformSame), List.of(sampler), 1));
        assertFalse(RhiDrawBatchPlanner.canMultiDrawTogether(
                drawableMesh, null, 1f, transformA, scissor, List.of(uniform), List.of(sampler), 1,
                drawableMesh, null, 1f, transformB, scissor, List.of(uniformSame), List.of(sampler), 1));
        assertFalse(RhiDrawBatchPlanner.canMultiDrawTogether(
                drawableMesh, null, 1f, null, scissor, List.of(uniform), List.of(), 1,
                drawableMesh, null, 1f, null, scissor, List.of(), List.of(), 1));
        assertFalse(RhiDrawBatchPlanner.canMultiDrawTogether(
                drawableMesh, null, 1f, null, null, List.of(), List.of(), 2,
                drawableMesh, null, 1f, null, null, List.of(), List.of(), 2));
        assertFalse(RhiDrawBatchPlanner.canMultiDrawTogether(
                emptyMesh, null, 1f, null, null, List.of(), List.of(), 1,
                drawableMesh, null, 1f, null, null, List.of(), List.of(), 1));

        var staticCalls = new ArrayList<String>();
        RenderPass staticPass = pass(staticCalls);
        GlobalScissorState.resetForNewFrame();
        NativeDrawScissor clipped = RhiScissorPlan.effective(new NativeDrawScissor(10, 20, 300, 100), 200, 100);
        assertEquals(new NativeDrawScissor(10, 20, 190, 80), clipped);
        RhiScissorPlan.apply(staticPass, clipped, 100);
        assertEquals("enableScissor:10,0,190,80", staticCalls.getLast());
        RhiScissorPlan.restore(staticPass, 200, 100);
        assertEquals("disableScissor", staticCalls.getLast());
        assertNull(RhiScissorPlan.effective(null, 200, 100));
    }

    private static GpuTextureView view(int width, int height, GpuFormat format) {
        GpuTexture texture = (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    case "getFormat" -> format;
                    case "isClosed" -> false;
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
                    default -> throw new AssertionError(method);
                });
    }

    private static GpuBuffer buffer(long size) {
        return (GpuBuffer) Proxy.newProxyInstance(GpuBuffer.class.getClassLoader(),
                new Class<?>[]{GpuBuffer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "size" -> size;
                    case "usage" -> 0;
                    case "isClosed" -> false;
                    case "slice" -> new GpuBufferSlice((GpuBuffer) proxy, 0L, size);
                    default -> throw new AssertionError(method);
                });
    }

    private static GpuSampler sampler() {
        return (GpuSampler) Proxy.newProxyInstance(GpuSampler.class.getClassLoader(),
                new Class<?>[]{GpuSampler.class}, (proxy, method, args) -> {
                    if (method.getName().equals("isClosed")) return false;
                    throw new AssertionError(method);
                });
    }

    private static RenderPass pass(List<String> calls) {
        return (RenderPass) Proxy.newProxyInstance(RenderPass.class.getClassLoader(),
                new Class<?>[]{RenderPass.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setUniform" -> {
                            if (args.length == 2) calls.add("setUniform:string");
                            else calls.add("setUniform:string," + (args[1] == null ? "null" : "view"));
                        }
                        case "setVertexBuffer" -> calls.add("setVertexBuffer:" + args[0]);
                        case "setIndexBuffer" -> calls.add("setIndexBuffer");
                        case "enableScissor" -> calls.add("enableScissor:" + args[0] + "," + args[1] + "," + args[2] + "," + args[3]);
                        case "disableScissor" -> calls.add("disableScissor");
                        case "close" -> { }
                        default -> throw new AssertionError(method);
                    }
                    return null;
                });
    }
}
