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
import static org.junit.jupiter.api.Assertions.*;

class UiComponentSizeBindingTest {
    private static final String KEY = "@component:4:Test:1:a:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoublePairCell> SIZE =
            UiComponentIdentity.doublePairState(10, 20, LOGICAL_PX);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> X =
            UiComponentIdentity.doubleState(10, LOGICAL_PX);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> Y =
            UiComponentIdentity.doubleState(20, LOGICAL_PX);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> WRONG =
            UiComponentIdentity.doubleState(3, SECONDS);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DerivedDoublePairCell> DERIVED =
            UiComponentIdentity.pairDoubleState(X, Y);

    private static UiNodeSpec root(UiNodeType kind, boolean height) {
        return UiNodeSpec.fromDetachedSnapshot(KEY, kind, UiProps.fromDetachedSnapshot(height
                ? Map.of("intrinsicWidth", 1f, "intrinsicHeight", 2f) : Map.of("intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    private static void size(UiRuntime runtime, float x, float y) {
        assertEquals(x, runtime.root().props().number("intrinsicWidth", -1));
        assertEquals(y, runtime.root().props().number("intrinsicHeight", -1));
    }

    @Test void directPairHasOneRevisionAndOnePublication() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            var pair = c.state(SIZE);
            runtime.bindComponentSize(c, SIZE);
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 10, 20);
            long revision = pair.revision();
            assertTrue(pair.set(30, 40));
            assertEquals(revision + 1, pair.revision());
            assertFalse(pair.set(30, 40));
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 30, 40);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertTrue(runtime.root().measureDirty());
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidSecondLaneDoesNotWriteFirstOrAcknowledge() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            var binding = runtime.bindComponentSize(c, SIZE);
            assertTrue(binding.publish());
            for (double invalid : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Math.nextUp((double) Float.MAX_VALUE), -1}) {
                c.state(SIZE).set(99, invalid);
                assertThrows(IllegalArgumentException.class, binding::publish);
                size(runtime, 10, 20);
            }
            c.state(SIZE).set(99, 80);
            assertTrue(binding.publish());
            size(runtime, 99, 80);
        } finally { runtime.releaseDocument(); }
    }

    @Test void composedPairUsesBothTransitiveInputsAndOneDirtyEntry() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            runtime.bindComponentSize(c, DERIVED);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(X).set(50);
            c.state(Y).set(60);
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 50, 60);
            c.state(Y).set(70);
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 50, 70);
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void admissionRejectsMixedUnitsAndMissingDestination() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c,
                    UiComponentIdentity.pairDoubleState(X, WRONG)));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c,
                    UiComponentIdentity.doublePairState(1, 2, SCALAR)));
            runtime.setTree(root(UiNodeType.SHAPE, false));
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c, SIZE));
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void pairAndScalarClaimsCannotOverlapInEitherAdmissionOrder() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            var width = runtime.bindComponentScalar(c, X, UiScalarProperty.INTRINSIC_WIDTH);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c, SIZE));
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 10, 2);
            width.close();
            var height = runtime.bindComponentScalar(c, Y, UiScalarProperty.INTRINSIC_HEIGHT);
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentSize(c, SIZE));
            height.close();
            var pair = runtime.bindComponentSize(c, SIZE);
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentScalar(c, X, UiScalarProperty.INTRINSIC_WIDTH));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentScalar(c, Y, UiScalarProperty.INTRINSIC_HEIGHT));
            assertTrue(pair.isActive());
            assertEquals(1, runtime.flushComponentStateBindings());
            size(runtime, 10, 20);
            pair.close();
            assertTrue(runtime.bindComponentScalar(c, Y, UiScalarProperty.INTRINSIC_HEIGHT).isActive());
        } finally { runtime.releaseDocument(); }
    }

    @Test void compatibleRootReplacementRevalidatesBothSlotsBeforeWriting() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE, true));
            var c = component(runtime);
            var binding = runtime.bindComponentSize(c, SIZE);
            assertTrue(binding.publish());
            runtime.setTree(root(UiNodeType.IMAGE, false));
            assertSame(c, component(runtime));
            assertThrows(IllegalArgumentException.class, binding::publish);
            size(runtime, 1, -1);
            runtime.setTree(root(UiNodeType.IMAGE, true));
            assertTrue(binding.publish());
            size(runtime, 10, 20);
            runtime.releaseDocument();
            assertFalse(binding.isActive());
        } finally { runtime.releaseDocument(); }
    }
}
