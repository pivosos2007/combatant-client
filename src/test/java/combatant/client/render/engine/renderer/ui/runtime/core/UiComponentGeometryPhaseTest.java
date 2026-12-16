/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static org.junit.jupiter.api.Assertions.*;

class UiComponentGeometryPhaseTest {
    private static final String KEY = "@component:4:Test:1:a:";
    private static final StateKey<GeometryCell> WIDTH = layoutWidthState();
    private static final StateKey<ProgramDoubleCell> FRACTION = scalarExpressionState(
            compile(new Unit[]{LOGICAL_PX}, Instruction.input(0), Instruction.constant(100, LOGICAL_PX),
                    Instruction.binary(DIVIDE, 0, 1)), List.of(WIDTH));

    private static UiNodeSpec root(UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(KEY, kind,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "runtimeOpacity", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    private static float opacity(UiRuntime runtime) { return runtime.root().props().number("runtimeOpacity", -1); }
    private static float width(UiRuntime runtime) { return runtime.root().props().number("intrinsicWidth", -1); }

    @Test void purePaintReachesTheCurrentRenderBoundaryButLayoutWritesStayPending() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var flag = booleanState(false);
            var size = longState(10);
            runtime.bindComponentScalar(c, selectDoubleState(flag, FRACTION, doubleState(.25)), RUNTIME_OPACITY);
            runtime.bindComponentFloat(c, size, "intrinsicWidth", v -> v);
            runtime.layout(null, 0, 0, 80, 20);
            assertEquals(.25f, opacity(runtime));
            assertEquals(10f, width(runtime));
            assertFalse(runtime.root().assignmentDirty());
            // Null render context is intentionally headless; UiRenderer returns before drawing.
            runtime.render(null, () -> {
                c.state(size).set(30);
                c.state(flag).set(true);
            });
            assertEquals(.8f, opacity(runtime));
            assertEquals(10f, width(runtime));
            assertFalse(runtime.root().assignmentDirty());
            assertEquals(0, runtime.flushGeometryPaintBindings());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(30f, width(runtime));
            assertTrue(runtime.root().assignmentDirty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void transitiveHostOperatorCannotExecuteInLatePaintEvenIfInitiallyInactive() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var flag = booleanState(true);
            var calls = new AtomicInteger();
            var host = derivedDoubleState(doubleState(.25), v -> { calls.incrementAndGet(); return v; });
            var selected = selectDoubleState(flag, FRACTION, host);
            // Hide the host dependency behind a pair lane and a compiled program.
            var lane = pairLaneState(pairDoubleState(selected, doubleState(0)), 0);
            var program = scalarExpressionState(compile(1, Instruction.input(0)), List.of(lane));
            var binding = runtime.bindComponentScalar(c, program, RUNTIME_OPACITY);
            assertFalse(binding.lateGeometryPaint());
            runtime.layout(null, 0, 0, 40, 20);
            assertEquals(1f, opacity(runtime));
            assertEquals(0, calls.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.4f, opacity(runtime));
            runtime.render(null, () -> c.state(flag).set(false));
            assertEquals(.4f, opacity(runtime));
            assertEquals(0, calls.get());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.25f, opacity(runtime));
            assertEquals(1, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void latePhaseCannotConsumeUnobservedCommittedTreeRevision() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            runtime.bindComponentScalar(c, FRACTION, RUNTIME_OPACITY);
            runtime.layout(null, 0, 0, 20, 10);
            assertEquals(.2f, opacity(runtime));
            runtime.setTree(root(UiNodeType.IMAGE));
            assertSame(c, component(runtime));
            runtime.root().applyLayoutBounds(new UiBounds(0, 0, 70, 10));
            runtime.root().finishAssignment();
            assertEquals(0, runtime.flushGeometryPaintBindings());
            assertEquals(1f, opacity(runtime));
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.7f, opacity(runtime));
        } finally { runtime.releaseDocument(); }
    }
}
