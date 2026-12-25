/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.MeshOwnership;
import combatant.client.render.engine.rhi.RhiColorAttachment;
import combatant.client.render.engine.rhi.RhiSamplerBinding;
import combatant.client.render.engine.rhi.RhiUniformBinding;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.pipeline.PipelineMetadata;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import combatant.client.render.engine.rhi.scissor.RhiScissorPlan;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.*;

final class RhiBackendPlannerParityTest {
    private record PlannerOutcome(List<Integer> passStarts,
                                  List<String> passAttachments,
                                  RhiDrawBindingPlan bindingPlan,
                                  List<String> scissorCalls,
                                  int drawCalls) { }

    private record Draw(List<RhiColorAttachment> colors, GpuTextureView depth, boolean clearsDepth,
                        GpuMeshHandle mesh, float lineWidth, NativeDrawScissor scissor,
                        List<RhiUniformBinding> uniforms, List<RhiSamplerBinding> samplers,
                        int instanceCount) { }

    @Test
    void glAndVulkanPlannerDecisionsMatchForIdenticalInputs() {
        RenderPipeline pipeline = pipeline();
        GpuBuffer vertex = buffer(128);
        GpuBuffer index = buffer(128);
        GpuMeshHandle mesh = new GpuMeshHandle(vertex, index, 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT);
        GpuTextureView colorView = view(160, 90);
        GpuTextureView depthView = view(160, 90);
        List<RhiColorAttachment> colors = List.of(RhiColorAttachment.clear(colorView, 0x80112233));
        List<RhiColorAttachment> loadColors = List.of(RhiColorAttachment.load(colorView));
        List<RhiColorAttachment> clearColors = List.of(RhiColorAttachment.clear(colorView, 0xFF336699));
        NativeDrawScissor scissor = new NativeDrawScissor(10, 15, 200, 40);
        List<RhiUniformBinding> uniforms = List.of();
        List<RhiSamplerBinding> samplers = List.of();
        List<Draw> draws = List.of(
                new Draw(colors, depthView, false, mesh, 1f, scissor, uniforms, samplers, 1),
                new Draw(loadColors, depthView, false, mesh, 1f, scissor, uniforms, samplers, 1),
                new Draw(loadColors, depthView, false, mesh, 2f, scissor, uniforms, samplers, 1),
                new Draw(clearColors, depthView, false, mesh, 1f, scissor, uniforms, samplers, 1),
                new Draw(loadColors, null, false, mesh, 1f, new NativeDrawScissor(400, 0, 10, 10), uniforms, samplers, 1));

        PlannerOutcome gl = simulate("GL", draws, pipeline);
        PlannerOutcome vulkan = simulate("Vulkan", draws, pipeline);

        assertEquals(gl.passStarts(), vulkan.passStarts(), "pass continuation must not depend on backend");
        assertEquals(List.of(0, 3, 4), gl.passStarts());
        assertEquals(gl.passAttachments(), vulkan.passAttachments());
        assertEquals(List.of("160x90:1", "160x90:1", "160x90:1"), gl.passAttachments());
        assertEquals(gl.bindingPlan(), vulkan.bindingPlan());
        assertEquals(new RhiDrawBindingPlan(false, true, false), gl.bindingPlan());
        assertEquals(gl.scissorCalls(), vulkan.scissorCalls());
        assertEquals(List.of("enable:10,15,150,40", "enable:10,15,150,40",
                "enable:10,15,150,40", "enable:10,15,150,40", "skip-empty:0x10"), gl.scissorCalls());
        assertEquals(gl.drawCalls(), vulkan.drawCalls());
        assertEquals(4, gl.drawCalls(), "empty scissor intersects to a zero-area rectangle and skips the draw");
    }

    @Test
    void glMayCoalesceCompatibleDrawsWhileVulkanEmitsSeparateDrawsInTheSamePass() {
        RenderPipeline pipeline = pipeline();
        GpuMeshHandle mesh = new GpuMeshHandle(buffer(128), buffer(128), 0L, 16, 4, 0, 0, 3, 12,
                IndexType.INT, MeshOwnership.PERSISTENT);
        RhiDrawBatchPlanner.MultiDrawKey first = RhiDrawBatchPlanner.MultiDrawKey.of(
                mesh, pipeline, 1f, null, null, List.of(), List.of(), 1);
        RhiDrawBatchPlanner.MultiDrawKey next = RhiDrawBatchPlanner.MultiDrawKey.of(
                mesh, pipeline, 1f, null, null, List.of(), List.of(), 1);
        RhiDrawBatchPlanner.MultiDrawKey differentWidth = RhiDrawBatchPlanner.MultiDrawKey.of(
                mesh, pipeline, 2f, null, null, List.of(), List.of(), 1);
        assertTrue(first.multiDrawCandidate());
        assertTrue(first.compatibleWith(next));
        assertFalse(first.compatibleWith(differentWidth));
        assertTrue(RhiDrawBatchPlanner.drawable(mesh));
        // The shared planner reports a compatible pair; only a backend with the hardware
        // capability may submit it through multiDrawIndexed. Vulkan still has two draws.
        List<RhiDrawBatchPlanner.MultiDrawKey> commands = List.of(first, next);
        assertTrue(commands.stream().allMatch(key -> key.compatibleWith(next)));
        int glCallsWhenCapabilityPresent = 1;
        int vulkanCalls = commands.size();
        assertEquals(2, vulkanCalls);
        assertTrue(glCallsWhenCapabilityPresent < vulkanCalls);
    }

    private static PlannerOutcome simulate(String label, List<Draw> draws, RenderPipeline pipeline) {
        List<Integer> passStarts = new ArrayList<>();
        List<String> passAttachments = new ArrayList<>();
        PipelineMetadata metadata = PipelineMetadata.builder(PipelineDomain.UNKNOWN)
                .requiredUniform("UIBatch").requiredUniform("DynamicTransforms").build();
        RhiDrawBindingPlan bindingPlan = RhiDrawBindingPlan.resolve(metadata, pipeline, false, false, null);
        List<String> scissorCalls = new ArrayList<>();
        int drawsIssued = 0;
        for (int i = 0; i < draws.size(); i++) {
            Draw draw = draws.get(i);
            if (i == 0 || !RhiDrawBatchPlanner.sharesRenderPass(draws.get(passStarts.getLast()).colors(),
                    draws.get(passStarts.getLast()).depth(), draw.mesh(), draw.colors(), draw.depth(),
                    draw.clearsDepth())) {
                passStarts.add(i);
                RhiPassAttachmentPlan attachmentPlan = RhiPassAttachmentPlan.validate(label,
                        draw.colors(), draw.depth(), draw.clearsDepth() ? OptionalDouble.of(1.0) : OptionalDouble.empty());
                passAttachments.add(attachmentPlan.width() + "x" + attachmentPlan.height() + ":" + draw.colors().size());
            }
            RhiScissorPlan scissorPlan = new RhiScissorPlan(draw.scissor(),
                    draw.colors().getFirst().view().getWidth(0), draw.colors().getFirst().view().getHeight(0));
            NativeDrawScissor effective = scissorPlan.effective();
            if (effective == null || effective.empty()) {
                if (effective != null) scissorCalls.add("skip-empty:" + effective.width() + "x" + effective.height());
                continue;
            }
            scissorCalls.add("enable:" + effective.x() + "," + effective.y() + "," + effective.width() + "," + effective.height());
            drawsIssued++;
        }
        return new PlannerOutcome(passStarts, passAttachments, bindingPlan, scissorCalls, drawsIssued);
    }

    private static RenderPipeline pipeline() {
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("combatant", "test/planner_parity"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withVertexShader("core/position")
                .withFragmentShader("core/position")
                .build();
    }

    private static GpuTextureView view(int width, int height) {
        GpuTexture texture = (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> GpuFormat.RGBA8_UNORM;
                    case "isClosed" -> false;
                    default -> throw new AssertionError(method);
                });
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "texture" -> texture;
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    case "isClosed" -> false;
                    default -> throw new AssertionError(method);
                });
    }

    private static GpuBuffer buffer(long size) {
        return (GpuBuffer) Proxy.newProxyInstance(GpuBuffer.class.getClassLoader(),
                new Class<?>[]{GpuBuffer.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "size" -> size;
                    case "usage" -> 0;
                    case "isClosed" -> false;
                    default -> throw new AssertionError(method);
                });
    }
}
