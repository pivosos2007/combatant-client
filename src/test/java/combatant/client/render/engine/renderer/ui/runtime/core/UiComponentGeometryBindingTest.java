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

import static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static org.junit.jupiter.api.Assertions.*;

class UiComponentGeometryBindingTest {
    private static final String KEY = "@component:4:Test:1:a:";
    private static final StateKey<GeometryCell> WIDTH = layoutWidthState(), HEIGHT = layoutHeightState();
    private static final StateKey<ProgramDoubleCell> FRACTION = scalarExpressionState(
            compile(new Unit[]{LOGICAL_PX}, Instruction.input(0), Instruction.constant(100, LOGICAL_PX),
                    Instruction.binary(DIVIDE, 0, 1)), List.of(WIDTH));

    private static UiNodeSpec root(UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(KEY, kind,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "intrinsicHeight", 2f, "runtimeOpacity", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    private static float opacity(UiRuntime runtime) { return runtime.root().props().number("runtimeOpacity", -1); }

    @Test void firstZeroAssignmentIsAValidSourceAndPublicationIsPaintOnly() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var width = c.state(WIDTH);
            assertFalse(width.isAvailable());
            assertThrows(IllegalStateException.class, width::get);
            var binding = runtime.bindComponentScalar(c, FRACTION, RUNTIME_OPACITY);
            assertFalse(binding.publish());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1f, opacity(runtime));
            // Actual native layout path: sameBounds skips the bounds write on a zero allocation.
            runtime.layout(null, 0, 0, 0, 0);
            assertTrue(width.isAvailable());
            assertEquals(0.0, width.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(0f, opacity(runtime));
            assertFalse(runtime.root().assignmentDirty());
            runtime.layout(null, 0, 0, 50, 20);
            assertEquals(50.0, width.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.5f, opacity(runtime));
            assertFalse(runtime.root().assignmentDirty());
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void positionHeightAndExternalBoundsDoNotNotifyWidthConsumers() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var width = c.state(WIDTH); var height = c.state(HEIGHT);
            runtime.bindComponentScalar(c, FRACTION, RUNTIME_OPACITY);
            runtime.layout(null, 0, 0, 40, 20);
            assertEquals(0, runtime.flushComponentStateBindings());
            long wr = width.revision(), hr = height.revision();
            runtime.layout(null, 12, 3, 40, 30);
            assertEquals(wr, width.revision());
            assertTrue(height.revision() > hr);
            assertEquals(0, runtime.flushComponentStateBindings());
            runtime.root().setBounds(new UiBounds(8, 8, 99, 99));
            assertEquals(40.0, width.get());
            assertEquals(30.0, height.get());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.4f, opacity(runtime));
        } finally { runtime.releaseDocument(); }
    }

    @Test void geometryCannotFeedLayoutEvenThroughAnInactiveBranchOrPair() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var selected = selectDoubleState(booleanState(false), WIDTH, doubleState(10, LOGICAL_PX));
            var pair = pairDoubleState(selected, HEIGHT);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, selected, INTRINSIC_WIDTH));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c, pair));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentDouble(c, FRACTION, "runtimeOpacity", v -> v));
            assertThrows(IllegalArgumentException.class, () -> c.state(derivedDoubleState(FRACTION, v -> v)));
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void replacementFencesOldGeometryAndRebindsOnlyAfterNewAssignment() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime); var width = c.state(WIDTH);
            var binding = runtime.bindComponentScalar(c, FRACTION, RUNTIME_OPACITY);
            runtime.layout(null, 0, 0, 25, 30);
            assertEquals(0, runtime.flushComponentStateBindings());
            var old = runtime.root();
            runtime.setTree(root(UiNodeType.IMAGE));
            assertSame(c, component(runtime));
            assertFalse(width.isAvailable());
            old.applyLayoutBounds(new UiBounds(0, 0, 99, 99)); old.finishAssignment();
            assertFalse(width.isAvailable());
            assertTrue(binding.publish());
            assertEquals(.25f, opacity(runtime));
            assertFalse(binding.publish());
            runtime.layout(null, 0, 0, 70, 40);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.7f, opacity(runtime));
            runtime.releaseDocument();
            assertFalse(binding.isActive());
            assertThrows(IllegalStateException.class, width::isAvailable);
        } finally { runtime.releaseDocument(); }
    }

    @Test void conditionalConstantBranchIsReadyWithoutGeometryAndSwitchWaitsForAssignment() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime); var flag = booleanState(false);
            var selected = selectDoubleState(flag, FRACTION, doubleState(.25));
            runtime.bindComponentScalar(c, selected, RUNTIME_OPACITY);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.25f, opacity(runtime));
            c.state(flag).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.25f, opacity(runtime));
            runtime.layout(null, 0, 0, 80, 10);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.8f, opacity(runtime));
        } finally { runtime.releaseDocument(); }
    }
}
