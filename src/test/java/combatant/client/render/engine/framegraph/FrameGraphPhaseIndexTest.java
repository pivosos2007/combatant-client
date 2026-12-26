/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.core.RenderPhase;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FrameGraphPhaseIndexTest {
    @Test
    void groupsExecutionNodesByPhaseWithOriginalScheduleIndexes() {
        RenderPassNode a1 = node("a1", RenderPhase.WORLD_POST_PRE_HAND);
        RenderPassNode b1 = node("b1", RenderPhase.NONE);
        RenderPassNode a2 = node("a2", RenderPhase.WORLD_POST_PRE_HAND);
        RenderPassNode b2 = node("b2", RenderPhase.NONE);
        List<RenderPassNode> executionNodes = List.of(a1, b1, a2, b2);
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(List.of(
                a1.contract(), b1.contract(), a2.contract(), b2.contract()));
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(compiled);

        EnumMap<RenderPhase, List<CombatantFrameGraph.PhasePass>> indexed =
                CombatantFrameGraph.indexPhasePasses(executionNodes, schedule);

        assertEquals(2, indexed.size());
        List<CombatantFrameGraph.PhasePass> preHand = indexed.get(RenderPhase.WORLD_POST_PRE_HAND);
        assertEquals(2, preHand.size());
        assertPass(preHand.get(0), 0, a1, schedule);
        assertPass(preHand.get(1), 2, a2, schedule);
        List<CombatantFrameGraph.PhasePass> none = indexed.get(RenderPhase.NONE);
        assertEquals(2, none.size());
        assertPass(none.get(0), 1, b1, schedule);
        assertPass(none.get(1), 3, b2, schedule);
        assertNull(indexed.get(RenderPhase.WORLD_POST_HAND));
        assertFalse(indexed.containsKey(RenderPhase.WORLD_POST_HAND));
        assertTrue(indexed.get(RenderPhase.WORLD_POST_PRE_HAND) instanceof List);
    }

    @Test
    void handlesEmptyExecutionAndRejectsMisalignedOrNullInputs() {
        CompiledFrameGraph emptyGraph = FrameGraphContractCompiler.compile(List.of());
        FrameGraphExecutionSchedule emptySchedule = FrameGraphExecutionSchedule.compile(emptyGraph);
        EnumMap<RenderPhase, List<CombatantFrameGraph.PhasePass>> empty =
                CombatantFrameGraph.indexPhasePasses(List.of(), emptySchedule);
        assertTrue(empty.isEmpty());

        RenderPassNode node = node("only", RenderPhase.NONE);
        CompiledFrameGraph graph = FrameGraphContractCompiler.compile(List.of(node.contract()));
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(graph);
        assertThrows(IllegalArgumentException.class,
                () -> CombatantFrameGraph.indexPhasePasses(List.of(node, node), schedule));
        assertThrows(IllegalArgumentException.class,
                () -> CombatantFrameGraph.indexPhasePasses(List.of(node), emptySchedule));
        assertThrows(IllegalArgumentException.class,
                () -> CombatantFrameGraph.indexPhasePasses(null, schedule));
        assertThrows(IllegalArgumentException.class,
                () -> CombatantFrameGraph.indexPhasePasses(List.of(node), null));
    }

    @Test
    void phasePassesExposeExactLiveNodeSchedulePairs() {
        RenderPassNode producer = node("producer", RenderPhase.WORLD_AFTER_ENTITIES);
        RenderPassNode consumer = node("consumer", RenderPhase.WORLD_AFTER_ENTITIES);
        FrameGraphPassContract dead = new FrameGraphPassContract(
                RenderPhase.WORLD_AFTER_ENTITIES,
                "dead",
                FrameGraphExecutionDomain.GRAPHICS,
                List.of(),
                false);
        RenderPassNode deadNode = new RenderPassNode(dead, ignored -> { });
        CompiledFrameGraph compiled = FrameGraphContractCompiler.compile(List.of(
                producer.contract(), deadNode.contract(), consumer.contract()));
        assertEquals(List.of("producer", "consumer"), compiled.orderedPasses().stream()
                .map(FrameGraphPassContract::label).toList());
        FrameGraphExecutionSchedule schedule = FrameGraphExecutionSchedule.compile(compiled);
        EnumMap<RenderPhase, List<CombatantFrameGraph.PhasePass>> indexed =
                CombatantFrameGraph.indexPhasePasses(List.of(producer, consumer), schedule);
        List<CombatantFrameGraph.PhasePass> passes = indexed.get(RenderPhase.WORLD_AFTER_ENTITIES);
        assertPass(passes.get(0), 0, producer, schedule);
        assertPass(passes.get(1), 1, consumer, schedule);
    }

    private static void assertPass(CombatantFrameGraph.PhasePass pass, int index,
                                   RenderPassNode node, FrameGraphExecutionSchedule schedule) {
        assertEquals(index, pass.scheduleIndex());
        assertSame(node, pass.node());
        assertSame(schedule.pass(index), pass.schedule());
    }

    private static RenderPassNode node(String label, RenderPhase phase) {
        return new RenderPassNode(
                FrameGraphPassContract.sideEffect(phase, label), () -> true, ignored -> { });
    }
}
