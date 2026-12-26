/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.schematic;

import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiComputePipeline;
import combatant.client.render.engine.rhi.shader.RhiMeshPipeline;
import combatant.client.render.engine.rhi.shader.RhiShaderStage;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class SchematicRenderPrewarmTest {
    private static final class ComputePipeline implements RhiComputePipeline {
        final String label;
        Runnable onClose = () -> { };
        ComputePipeline(String label) { this.label = label; }
        @Override public String label() { return label; }
        @Override public void close() { onClose.run(); }
    }

    private static final class MeshPipeline implements RhiMeshPipeline {
        final String label;
        Runnable onClose = () -> { };
        MeshPipeline(String label) { this.label = label; }
        @Override public String label() { return label; }
        @Override public int controlPoints() { return 0; }
        @Override public void close() { onClose.run(); }
    }

    private record Harness(CombatantRhi rhi, RenderResourceManager resources,
                           List<String> compiledCompute, List<String> compiledMesh,
                           List<Object> pipelines, int[] closes) { }

    private static Harness harness(boolean supported) {
        var resources = new RenderResourceManager();
        var compute = new ArrayList<String>();
        var mesh = new ArrayList<String>();
        var pipelines = new ArrayList<Object>();
        int[] closes = {0};
        var backend = (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "supports" -> supported && args[0] == RhiShaderStage.COMPUTE;
                    case "createComputePipeline" -> {
                        var descriptor = (ComputePipelineDescriptor) args[0];
                        if (!supported) throw new UnsupportedOperationException("compute unavailable");
                        compute.add(descriptor.label());
                        ComputePipeline pipeline = new ComputePipeline(descriptor.label());
                        pipeline.onClose = () -> closes[0]++;
                        pipelines.add(pipeline);
                        yield pipeline;
                    }
                    case "createMeshPipeline" -> {
                        var descriptor = (MeshPipelineDescriptor) args[0];
                        mesh.add(descriptor.label());
                        MeshPipeline pipeline = new MeshPipeline(descriptor.label());
                        pipeline.onClose = () -> closes[0]++;
                        pipelines.add(pipeline);
                        yield pipeline;
                    }
                    default -> throw new AssertionError(method);
                });
        var rhi = (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "advancedShaders" -> backend;
                    case "resources" -> resources;
                    default -> throw new AssertionError(method);
                });
        return new Harness(rhi, resources, compute, mesh, pipelines, closes);
    }

    @Test
    void prewarmsComputeAndMeshPipelinesOnceAndReusesCachedHandles() {
        Harness harness = harness(true);

        SchematicGpuRenderer.prewarm(harness.rhi());
        assertEquals(2, harness.compiledCompute().size());
        assertEquals(List.of("Schematic reset indirect", "Schematic compact visible chunks"), harness.compiledCompute());
        assertEquals(List.of("Schematic depth-tested instancing"), harness.compiledMesh());

        SchematicGpuRenderer.prewarm(harness.rhi());
        assertEquals(2, harness.compiledCompute().size());
        assertEquals(1, harness.compiledMesh().size());

        harness.pipelines().forEach(pipeline -> assertTrue(pipeline instanceof RhiComputePipeline || pipeline instanceof RhiMeshPipeline));
        harness.resources().onReload();
        SchematicGpuRenderer.prewarm(harness.rhi());
        assertEquals(4, harness.compiledCompute().size());
        assertEquals(2, harness.compiledMesh().size());
        harness.resources().close();
        assertEquals(6, harness.closes()[0]);
    }

    @Test
    void unsupportedComputeStagesAreSkippedWithoutCompilingUnusedPipelines() {
        Harness unsupported = harness(false);

        SchematicGpuRenderer.prewarm(unsupported.rhi());
        SchematicGpuRenderer.prewarm(unsupported.rhi());
        assertTrue(unsupported.compiledCompute().isEmpty());
        assertTrue(unsupported.compiledMesh().isEmpty());
        assertDoesNotThrow(() -> SchematicGpuRenderer.prewarm(null));
        unsupported.resources().close();
    }
}
