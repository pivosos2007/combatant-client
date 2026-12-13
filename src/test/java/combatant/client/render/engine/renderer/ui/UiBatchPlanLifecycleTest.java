/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiBatchPlanLifecycleTest {
    @Test
    void compiledPlansDoNotAliasReusableCompilerStorage() {
        UiPassCompiler compiler = new UiPassCompiler();
        compiler.enqueue("first", 2, (frame, rhi) -> {});
        UiBatchPlan first = compiler.compile(null);
        compiler.enqueue("second", 3, (frame, rhi) -> {});
        UiBatchPlan second = compiler.compile(null);

        assertFalse(compiler.hasPendingWork());
        assertEquals("first", first.passes().getFirst().label());
        assertEquals(2, first.orderedBatchCount());
        assertEquals("second", second.passes().getFirst().label());
        assertEquals(3, second.orderedBatchCount());
        assertTrue(compiler.compile(null).passes().isEmpty());
    }

    @Test
    void coalescingKeepsCallbacksInOrderAcrossBarrierAndScratchReuse() {
        UiPassCompiler compiler = new UiPassCompiler();
        ArrayList<String> order = new ArrayList<>();
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> order.add("a"));
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> order.add("b"));
        compiler.enqueue("barrier", 1, (frame, rhi) -> order.add("barrier"));
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> order.add("c"));
        UiBatchPlan plan = compiler.compile(null);
        compiler.enqueue("later", 1, (frame, rhi) -> order.add("later"));
        compiler.compile(null);

        assertEquals(3, plan.compiledPassCount());
        assertEquals(4, plan.orderedBatchCount());
        for (UiBatchPlan.Pass pass : plan.claimPasses()) pass.executeWork(null, null);
        assertEquals(List.of("a", "b", "barrier", "c"), order);
        assertTrue(plan.passes().isEmpty());
        assertThrows(IllegalStateException.class, plan::claimPasses);
    }

    @Test
    void missingBackendConsumesPlanWithoutRetainingWorkOrMutatingEmpty() {
        UiPassCompiler compiler = new UiPassCompiler();
        compiler.enqueue("discard", 2, (frame, rhi) -> fail("must not execute"));
        UiBatchPlan plan = compiler.compile(null);
        UiPassExecutor executor = new UiPassExecutor();
        assertSame(plan, executor.execute(plan, null, null));
        assertSame(plan, executor.lastPlan());
        assertEquals(1, plan.compiledPassCount());
        assertEquals(2, plan.orderedBatchCount());
        assertEquals(0, plan.rhiDrawCommandCount());
        assertTrue(plan.passes().isEmpty());
        assertThrows(IllegalStateException.class, () -> executor.execute(plan, null, null));
        assertSame(UiBatchPlan.EMPTY, executor.execute(null, null, null));
        assertSame(UiBatchPlan.EMPTY, executor.execute(null, null, null));
    }
    @Test
    void declaredFallbackTargetsRemainVisibleWithoutForcingEagerAcquisition() {
        var target = TransientTargetDescriptor.frame("fallback", 128, 64, false, "test");
        var eager = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 1, List.of(), List.of(target), (frame, rhi) -> {});
        var lazy = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 1, List.of(), List.of(target),
                UiBatchPlan.TargetAcquisition.ON_DEMAND, (frame, rhi) -> {});
        assertEquals(UiBatchPlan.TargetAcquisition.EAGER, eager.targetAcquisition());
        assertEquals(List.of(target), lazy.transientTargets());
        assertEquals(UiBatchPlan.TargetAcquisition.ON_DEMAND, lazy.targetAcquisition());
        assertTrue(eager.canCoalesceDirect());
        assertFalse(lazy.canCoalesceDirect());
    }

    @Test
    void onDemandDeclarationListIsImmutable() {
        var target = TransientTargetDescriptor.frame("fallback", 128, 64, false, "test");
        var targets = new ArrayList<>(List.of(target));
        var pass = new UiBatchPlan.Pass("effect", 1, List.of(), targets,
                UiBatchPlan.TargetAcquisition.ON_DEMAND, (frame, rhi) -> {});
        targets.clear();
        assertEquals(List.of(target), pass.transientTargets());
        assertThrows(UnsupportedOperationException.class, () -> pass.transientTargets().clear());
    }
    @Test
    void explicitReplayBoundaryPreservesPainterOrderAcrossCompiledPasses() {
        var a = new DrawToken("ordinary-primary");
        var b = new DrawToken("native-primary");
        var c = new DrawToken("ordinary-replay");
        var d = new DrawToken("native-replay");
        var e = new DrawToken("next-primary");
        var f = new DrawToken("next-replay");
        var scratch = new ArrayList<RhiGraphicsCommand>(List.of(a, b, c, d));
        var first = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 2, scratch, List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 2, (frame, rhi) -> {});
        var second = new UiBatchPlan.Pass("Ui.RhiDrawSequence", 1, List.of(e, f), List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 1, (frame, rhi) -> {});
        scratch.clear();
        var primary = new ArrayList<RhiGraphicsCommand>();
        var replays = new ArrayList<RhiGraphicsCommand>();
        UiPassCompiler.appendPassDraws(first, primary, replays);
        UiPassCompiler.appendPassDraws(second, primary, replays);
        assertEquals(List.of(a, b, e), primary);
        assertEquals(List.of(c, d, f), replays);
        assertEquals(List.of(a, b, c, d), first.drawCommands());
        assertThrows(UnsupportedOperationException.class, () -> first.drawCommands().clear());
    }

    @Test
    void replayBoundaryMustBeWithinDrawRange() {
        var draws = List.of(new DrawToken("primary"));
        assertThrows(IllegalArgumentException.class, () -> new UiBatchPlan.Pass("ui", 1, draws, List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, -1, (frame, rhi) -> {}));
        assertThrows(IllegalArgumentException.class, () -> new UiBatchPlan.Pass("ui", 1, draws, List.of(),
                UiBatchPlan.TargetAcquisition.EAGER, 2, (frame, rhi) -> {}));
        assertEquals(1, new UiBatchPlan.Pass("ui", 1, draws, (frame, rhi) -> {}).replayStart());
    }

    private record DrawToken(String name) implements RhiGraphicsCommand {
        @Override public GpuMeshHandle mesh() { return null; }
    }
}
