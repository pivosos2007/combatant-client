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

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScalarPropertyBindingTest {
    private static final String KEY = "@component:4:Test:1:a:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> WIDTH =
            UiComponentIdentity.doubleState(10, LOGICAL_PX);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> OPACITY =
            UiComponentIdentity.doubleState(.5, SCALAR);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> TIME =
            UiComponentIdentity.doubleState(2, SECONDS);

    private static UiNodeSpec root(UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(KEY, kind,
                UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 1f, "intrinsicHeight", 2f, "runtimeOpacity", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    private static void clean(UiNode node) { node.finishMeasurement(); node.finishAssignment(); }

    @Test void typedDestinationsUseTheExistingLayoutAndPaintWritePath() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            runtime.bindComponentScalar(c, WIDTH, INTRINSIC_WIDTH);
            runtime.bindComponentScalar(c, WIDTH, INTRINSIC_HEIGHT);
            runtime.bindComponentScalar(c, OPACITY, RUNTIME_OPACITY);
            var node = runtime.root(); clean(node);
            assertEquals(3, runtime.flushComponentStateBindings());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
            assertEquals(10f, node.props().number("intrinsicHeight", -1));
            assertEquals(.5f, node.props().number("runtimeOpacity", -1));
            assertTrue(node.measureDirty());
            clean(node);
            c.state(OPACITY).set(.25);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertFalse(node.assignmentDirty());
            assertEquals(.25f, node.props().number("runtimeOpacity", -1));
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void incompatibleUnitsAndUnconsumedDestinationsAreRejectedBeforeAdmission() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, TIME, INTRINSIC_WIDTH));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, WIDTH, RUNTIME_OPACITY));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, OPACITY, INTRINSIC_HEIGHT));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentDouble(c, WIDTH, "runtimeOpacity", v -> v));
            runtime.setTree(root(UiNodeType.PANEL));
            assertSame(c, component(runtime));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, WIDTH, INTRINSIC_WIDTH));
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void compatibleRootReplacementRevalidatesTheNativeConsumer() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var binding = runtime.bindComponentScalar(c, WIDTH, INTRINSIC_WIDTH);
            assertTrue(binding.publish());
            runtime.setTree(root(UiNodeType.PANEL));
            assertSame(c, component(runtime));
            assertThrows(IllegalArgumentException.class, binding::publish);
            assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            runtime.setTree(root(UiNodeType.IMAGE));
            assertSame(c, component(runtime));
            assertTrue(binding.publish());
            assertEquals(10f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void rejectsFiniteDoubleOutsideFloatRangeBeforeRoundingAndCanRecover() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var binding = runtime.bindComponentScalar(c, WIDTH, INTRINSIC_WIDTH);
            assertTrue(binding.publish());
            double outside = Math.nextUp((double) Float.MAX_VALUE);
            assertEquals(Float.MAX_VALUE, (float) outside);
            c.state(WIDTH).set(outside);
            assertThrows(IllegalArgumentException.class, binding::publish);
            assertEquals(10f, runtime.root().props().number("intrinsicWidth", -1));
            c.state(WIDTH).set(20);
            assertTrue(binding.publish());
            assertEquals(20f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }
}
