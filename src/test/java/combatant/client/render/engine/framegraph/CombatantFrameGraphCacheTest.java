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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CombatantFrameGraphCacheTest {
    private static final FrameGraphResourceKey RESOURCE = FrameGraphResourceKey.transientBuffer("scene-color");
    private static final Consumer<combatant.client.render.engine.core.RenderFrameContext> CALLBACK = ignored -> {};

    @Test
    void stablePhaseCompilationIsReusedButEnablePredicateIsSampledEveryCall() {
        try (CombatantFrameGraph graph = new CombatantFrameGraph()) {
            AtomicInteger evaluations = new AtomicInteger();
            boolean[] enabled = {true};
            var contract = new FrameGraphPassContract(RenderPhase.WORLD_POST_HAND, "effect",
                    FrameGraphExecutionDomain.GRAPHICS,
                    List.of(FrameGraphResourceUse.write(RESOURCE)), true);
            graph.add(contract, () -> {
                evaluations.incrementAndGet();
                return enabled[0];
            }, CALLBACK);

            CompiledFrameGraph first = graph.compile(RenderPhase.WORLD_POST_HAND);
            CompiledFrameGraph second = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertSame(first, second, "unchanged nodes and declarations must reuse the compiled graph");
            assertEquals(2, evaluations.get(), "predicates are sampled by every compile request");

            enabled[0] = false;
            CompiledFrameGraph disabled = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertNotSame(first, disabled);
            assertEquals(0, disabled.orderedPasses().size());
            assertEquals(3, evaluations.get());

            CompiledFrameGraph disabledAgain = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertSame(disabled, disabledAgain);
            assertEquals(4, evaluations.get());

            enabled[0] = true;
            CompiledFrameGraph reenabled = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertEquals(1, reenabled.orderedPasses().size());
            assertEquals("effect", reenabled.orderedPasses().getFirst().label());
            assertNotSame(disabled, reenabled);
        }
    }

    @Test
    void registrationAndDeclarationChangesInvalidateCachedCompilations() {
        try (CombatantFrameGraph graph = new CombatantFrameGraph()) {
            var write = new FrameGraphPassContract(RenderPhase.WORLD_AFTER_ENTITIES, "write",
                    FrameGraphExecutionDomain.GRAPHICS,
                    List.of(FrameGraphResourceUse.write(RESOURCE)), true);
            graph.add(write, CALLBACK);
            CompiledFrameGraph withoutDeclaration = graph.compileFrame();
            assertTrue(withoutDeclaration.physicalPlan().physicalAllocations().isEmpty());

            graph.declare(RESOURCE, descriptor(64));
            CompiledFrameGraph declared = graph.compileFrame();
            assertNotSame(withoutDeclaration, declared);
            assertEquals(1, declared.physicalPlan().physicalAllocations().size());
            assertEquals(descriptor(64).approximateByteSize(), declared.physicalPlan().memoryEstimate().transientLogicalBytes());
            assertSame(declared, graph.compileFrame());

            graph.declare(RESOURCE, descriptor(128));
            CompiledFrameGraph resized = graph.compileFrame();
            assertNotSame(declared, resized);
            assertEquals(descriptor(128).approximateByteSize(), resized.physicalPlan().memoryEstimate().transientLogicalBytes());

            var second = new FrameGraphPassContract(RenderPhase.WORLD_AFTER_ENTITIES, "read",
                    FrameGraphExecutionDomain.COMPUTE,
                    List.of(FrameGraphResourceUse.read(RESOURCE)), true);
            graph.add(second, CALLBACK);
            CompiledFrameGraph extended = graph.compileFrame();
            assertNotSame(resized, extended);
            assertEquals(2, extended.orderedPasses().size());
            assertEquals(1, extended.dependencies().size());
            assertSame(extended, graph.compileFrame());

            graph.clear();
            CompiledFrameGraph cleared = graph.compileFrame();
            assertNotSame(extended, cleared);
            assertTrue(cleared.orderedPasses().isEmpty());
            assertTrue(graph.compile(RenderPhase.WORLD_AFTER_ENTITIES).orderedPasses().isEmpty());
        }
    }

    @Test
    void phaseAndFrameCachesStaySeparateAndInactivePhasesDoNotReuseOtherPhaseGraphs() {
        try (CombatantFrameGraph graph = new CombatantFrameGraph()) {
            var nonePass = new FrameGraphPassContract(RenderPhase.NONE, "none-pass",
                    FrameGraphExecutionDomain.GRAPHICS,
                    List.of(FrameGraphResourceUse.write(RESOURCE)), true);
            var worldPass = new FrameGraphPassContract(RenderPhase.WORLD_POST_PRE_HAND, "world-pass",
                    FrameGraphExecutionDomain.GRAPHICS,
                    List.of(FrameGraphResourceUse.write(RESOURCE)), true);
            graph.add(nonePass, CALLBACK);
            graph.add(worldPass, CALLBACK);
            graph.declare(RESOURCE, descriptor(64));

            CompiledFrameGraph none = graph.compile(RenderPhase.NONE);
            CompiledFrameGraph world = graph.compile(RenderPhase.WORLD_POST_PRE_HAND);
            CompiledFrameGraph frame = graph.compileFrame();
            assertNotSame(none, world);
            assertNotSame(none, frame);
            assertEquals(List.of("none-pass"), labels(none));
            assertEquals(List.of("world-pass"), labels(world));
            assertEquals(List.of("none-pass", "world-pass"), labels(frame));
            assertSame(none, graph.compile(RenderPhase.NONE));
            assertSame(world, graph.compile(RenderPhase.WORLD_POST_PRE_HAND));
            assertSame(frame, graph.compileFrame());

            graph.clear();
            graph.add(nonePass, CALLBACK);
            graph.add(worldPass, CALLBACK);
            graph.declare(RESOURCE, descriptor(64));
            assertNotSame(none, graph.compile(RenderPhase.NONE));
            assertNotSame(frame, graph.compileFrame());
        }
    }

    @Test
    void deadTransientNodesAreEliminatedFromCompiledGraphsButStillTrackEnabledSet() {
        try (CombatantFrameGraph graph = new CombatantFrameGraph()) {
            boolean[] enabled = {true};
            var dead = new FrameGraphPassContract(RenderPhase.WORLD_POST_HAND, "dead",
                    FrameGraphExecutionDomain.GRAPHICS,
                    List.of(FrameGraphResourceUse.write(RESOURCE)), false);
            var live = new FrameGraphPassContract(RenderPhase.WORLD_POST_HAND, "live",
                    FrameGraphExecutionDomain.GRAPHICS, List.of(), true);
            graph.add(dead, () -> enabled[0], CALLBACK);
            graph.add(live, CALLBACK);

            CompiledFrameGraph first = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertEquals(List.of("live"), labels(first));
            assertSame(first, graph.compile(RenderPhase.WORLD_POST_HAND));

            enabled[0] = false;
            CompiledFrameGraph disabled = graph.compile(RenderPhase.WORLD_POST_HAND);
            assertNotSame(first, disabled);
            assertEquals(List.of("live"), labels(disabled));
        }
    }

    private static List<String> labels(CompiledFrameGraph graph) {
        return graph.orderedPasses().stream().map(FrameGraphPassContract::label).toList();
    }

    private static final Std430StructLayout LAYOUT = Std430StructLayout.builder()
            .member("value", Std430Type.UINT).build();

    private static FrameGraphBufferDescriptor descriptor(int capacity) {
        return new FrameGraphBufferDescriptor(new StorageBufferDescriptor(
                "test", LAYOUT, capacity, StorageAccess.READ_WRITE, false, false));
    }
}
