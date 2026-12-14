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
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static org.junit.jupiter.api.Assertions.*;

class UiComponentGeometryReferenceTest {
    private static final String KEY = "@component:4:Test:1:a:";
    private static final StateKey<GeometryCell> X = layoutXState(), Y = layoutYState();
    private static final StateKey<ProgramDoubleCell> FRACTION = scalarExpressionState(
            compile(new Unit[]{LOGICAL_PX}, Instruction.input(0), Instruction.constant(100, LOGICAL_PX),
                    Instruction.binary(DIVIDE, 0, 1)), List.of(X));

    private static UiNodeSpec root(UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(KEY, kind,
                UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f, "intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    private static UiComponentIdentity component(UiRuntime runtime) {
        return runtime.root().componentIdentities().getFirst();
    }

    @Test void coordinateRevisionsAndSameBoundaryPaintAreIndependentOfSize() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime);
            var x = c.state(X); var y = c.state(Y); var w = c.state(layoutWidthState());
            var ref = runtime.componentGeometry(c);
            assertFalse(ref.isAvailable());
            assertThrows(IllegalStateException.class, ref::layoutBounds);
            runtime.bindComponentScalar(c, FRACTION, RUNTIME_OPACITY);
            runtime.layout(null, 20, -4, 80, 30);
            assertEquals(new UiBounds(20, -4, 80, 30), ref.layoutBounds());
            assertEquals(.2f, runtime.root().props().number("runtimeOpacity", -1));
            long xr = x.revision(), yr = y.revision(), wr = w.revision();
            runtime.layout(null, 40, -4, 80, 30);
            assertTrue(x.revision() > xr);
            assertEquals(yr, y.revision());
            assertEquals(wr, w.revision());
            assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
            assertFalse(runtime.root().assignmentDirty());
            assertThrows(IllegalArgumentException.class, () -> runtime.bindComponentScalar(c, X, INTRINSIC_WIDTH));
        } finally { runtime.releaseDocument(); }
    }

    @Test void referenceSurvivesCompatibleReplacementButNotRetirement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime); var ref = runtime.componentGeometry(c);
            runtime.layout(null, 1, 2, 30, 40);
            var old = runtime.root();
            old.setBounds(new UiBounds(99, 99, 99, 99));
            assertEquals(new UiBounds(1, 2, 30, 40), ref.layoutBounds());
            runtime.setTree(root(UiNodeType.IMAGE));
            assertSame(c, component(runtime));
            assertSame(ref, runtime.componentGeometry(c));
            assertFalse(ref.isAvailable());
            old.finishAssignment();
            assertFalse(ref.isAvailable());
            runtime.layout(null, 5, 6, 70, 80);
            assertEquals(new UiBounds(5, 6, 70, 80), ref.layoutBounds());
            runtime.releaseDocument();
            assertFalse(ref.isAvailable());
            assertThrows(IllegalStateException.class, ref::layoutBounds);
        } finally { runtime.releaseDocument(); }
    }

    @Test void referenceAdmissionIsDocumentAndOwnerThreadFenced() throws InterruptedException {
        var first = new UiRuntime(); var second = new UiRuntime();
        try {
            first.setTree(root(UiNodeType.SHAPE)); second.setTree(root(UiNodeType.SHAPE));
            var c = component(first);
            assertThrows(IllegalArgumentException.class, () -> second.componentGeometry(c));
            var ref = first.componentGeometry(c);
            first.layout(null, 0, 0, 10, 10);
            var error = new AtomicReference<Throwable>();
            var thread = new Thread(() -> {
                try { ref.layoutBounds(); }
                catch (Throwable failure) { error.set(failure); }
            });
            thread.start(); thread.join();
            assertInstanceOf(IllegalStateException.class, error.get());
            c.owner().close();
            assertFalse(ref.isAvailable());
        } finally { first.releaseDocument(); second.releaseDocument(); }
    }

    @Test void invalidCoordinatesDoNotExposePartialGeometry() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(root(UiNodeType.SHAPE));
            var c = component(runtime); var ref = runtime.componentGeometry(c);
            var x = c.state(X);
            runtime.layout(null, 0, 0, 10, 10);
            long revision = x.revision();
            runtime.root().applyLayoutBounds(new UiBounds(Float.NaN, 0, 10, 10));
            runtime.root().finishAssignment();
            assertFalse(ref.isAvailable());
            assertFalse(x.isAvailable());
            assertTrue(x.revision() > revision);
            assertThrows(IllegalStateException.class, x::get);
            runtime.root().applyLayoutBounds(new UiBounds(-2, 0, 10, 10));
            runtime.root().finishAssignment();
            assertEquals(-2.0, x.get());
            assertTrue(ref.isAvailable());
        } finally { runtime.releaseDocument(); }
    }
}
