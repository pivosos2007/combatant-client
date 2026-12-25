/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FrameGraphDeadPassTest {
    private static final FrameGraphResourceKey T = FrameGraphResourceKey.transientBuffer("t");
    private static final FrameGraphResourceKey U = FrameGraphResourceKey.transientBuffer("u");
    private static final FrameGraphResourceKey EXTERNAL = FrameGraphResourceKey.external("external");
    private static final FrameGraphResourceKey PERSISTENT = FrameGraphResourceKey.persistentBuffer("persistent");

    @Test
    void unreferencedTransientPassesAreEliminatedAndLiveOrderIsPreserved() {
        var deadWrite = pass("dead-write", false, FrameGraphResourceUse.write(T));
        var deadRead = pass("dead-read", false, FrameGraphResourceUse.read(T), FrameGraphResourceUse.write(U));
        var live = pass("live", true);
        var deadTail = pass("dead-tail", false, FrameGraphResourceUse.write(U));

        CompiledFrameGraph graph = FrameGraphContractCompiler.compile(
                List.of(deadWrite, deadRead, live, deadTail));

        assertEquals(List.of("live"), labels(graph));
        assertTrue(graph.dependencies().isEmpty());
        assertEquals(1, FrameGraphExecutionSchedule.compile(graph).passCount());
    }

    @Test
    void transientProducersAndChainsRequiredByLivePassesAreRetained() {
        var producer = pass("producer", false, FrameGraphResourceUse.write(T));
        var transform = pass("transform", false,
                FrameGraphResourceUse.read(T), FrameGraphResourceUse.write(U));
        var present = pass("present", true, FrameGraphResourceUse.read(U));
        var deadRewrite = pass("dead-rewrite", false, FrameGraphResourceUse.write(T));

        CompiledFrameGraph graph = FrameGraphContractCompiler.compile(
                List.of(producer, transform, present, deadRewrite));

        assertEquals(List.of("producer", "transform", "present"), labels(graph));
        assertEquals(2, graph.dependencies().size());
        assertDependency(graph.dependencies().get(0), 0, 1, T, CompiledFrameGraph.Hazard.READ_AFTER_WRITE);
        assertDependency(graph.dependencies().get(1), 1, 2, U, CompiledFrameGraph.Hazard.READ_AFTER_WRITE);
    }

    @Test
    void externalAndPersistentWritersSurviveWithoutConsumers() {
        var producer = pass("producer", false, FrameGraphResourceUse.write(T));
        var external = pass("external", false, FrameGraphResourceUse.read(T), FrameGraphResourceUse.write(EXTERNAL));
        var persistent = pass("persistent", false, FrameGraphResourceUse.write(PERSISTENT));
        var deadTail = pass("dead-tail", false, FrameGraphResourceUse.write(U));

        CompiledFrameGraph graph = FrameGraphContractCompiler.compile(
                List.of(producer, external, persistent, deadTail));

        assertEquals(List.of("producer", "external", "persistent"), labels(graph));
        assertEquals(1, graph.dependencies().size());
        assertDependency(graph.dependencies().getFirst(), 0, 1, T, CompiledFrameGraph.Hazard.READ_AFTER_WRITE);
    }

    @Test
    void zeroOutputPassesWithoutSideEffectsAreEliminated() {
        var probe = pass("probe", false, FrameGraphResourceUse.read(EXTERNAL));

        CompiledFrameGraph graph = FrameGraphContractCompiler.compile(List.of(probe));

        assertTrue(graph.orderedPasses().isEmpty());
    }

    @Test
    void physicalPlanCoversOnlySurvivingPasses() {
        FrameGraphResourceDeclaration declaration = new FrameGraphResourceDeclaration(T, descriptor(64));
        var deadWriter = pass("dead-writer", false, FrameGraphResourceUse.write(T));
        var live = pass("live", true);

        CompiledFrameGraph eliminated = FrameGraphContractCompiler.compile(
                List.of(deadWriter, live), Map.of(T, declaration));
        assertEquals(List.of("live"), labels(eliminated));
        assertTrue(eliminated.physicalPlan().physicalAllocations().isEmpty());

        var producer = pass("producer", false, FrameGraphResourceUse.write(T));
        var consumer = pass("consumer", true, FrameGraphResourceUse.read(T));
        CompiledFrameGraph planned = FrameGraphContractCompiler.compile(
                List.of(producer, consumer), Map.of(T, declaration));
        assertEquals(List.of("producer", "consumer"), labels(planned));
        assertEquals(1, planned.physicalPlan().physicalAllocations().size());
        assertEquals(List.of(T), planned.physicalPlan().physicalAllocations().getFirst().logicalResources());
    }

    @Test
    void invalidContractsStillFailBeforeElimination() {
        var deadUnproducedRead = pass("dead-read", false, FrameGraphResourceUse.read(T));
        assertThrows(IllegalStateException.class,
                () -> FrameGraphContractCompiler.compile(List.of(deadUnproducedRead)));

        var dead = pass("duplicate", false, FrameGraphResourceUse.write(T));
        var live = pass("duplicate", true);
        assertThrows(IllegalArgumentException.class,
                () -> FrameGraphContractCompiler.compile(List.of(dead, live)));
    }

    private static FrameGraphPassContract pass(String label, boolean sideEffect, FrameGraphResourceUse... uses) {
        return new FrameGraphPassContract(RenderPhase.NONE, label,
                FrameGraphExecutionDomain.GRAPHICS, List.of(uses), sideEffect);
    }

    private static List<String> labels(CompiledFrameGraph graph) {
        return graph.orderedPasses().stream().map(FrameGraphPassContract::label).toList();
    }

    private static void assertDependency(CompiledFrameGraph.Dependency dependency,
                                         int producer, int consumer, FrameGraphResourceKey resource,
                                         CompiledFrameGraph.Hazard hazard) {
        assertEquals(producer, dependency.producerIndex());
        assertEquals(consumer, dependency.consumerIndex());
        assertEquals(resource, dependency.resource());
        assertEquals(hazard, dependency.hazard());
    }

    private static final Std430StructLayout LAYOUT = Std430StructLayout.builder()
            .member("value", Std430Type.UINT).build();

    private static FrameGraphBufferDescriptor descriptor(int capacity) {
        return new FrameGraphBufferDescriptor(new StorageBufferDescriptor(
                "test", LAYOUT, capacity, StorageAccess.READ_WRITE, false, false));
    }
}
