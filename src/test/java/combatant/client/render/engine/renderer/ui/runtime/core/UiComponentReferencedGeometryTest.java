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
import static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.GeometryAxis.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.*;
import static org.junit.jupiter.api.Assertions.*;

class UiComponentReferencedGeometryTest {
    private static final String A = "@component:4:Test:1:a:", B = "@component:4:Test:1:b:";
    private static UiNodeSpec spec(String key, UiNodeType type) {
        return UiNodeSpec.fromDetachedSnapshot(key, type,
                UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f, "intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }
    private static UiComponentIdentity identity(UiNode node) { return node.componentIdentities().getFirst(); }
    private static StateKey<ProgramDoubleCell> fraction(StateKey<? extends DoubleValueCell> input) {
        return scalarExpressionState(compile(new Unit[]{LOGICAL_PX}, Instruction.input(0),
                Instruction.constant(100, LOGICAL_PX), Instruction.binary(DIVIDE, 0, 1)), List.of(input));
    }
    private static void assign(UiNode node, float x, float width) {
        node.applyLayoutBounds(new UiBounds(x, 0, width, 10));
        node.finishAssignment();
    }
    private static float opacity(UiNode node) { return node.props().number("runtimeOpacity", -1); }

    @Test void foreignAxisFeedsConsumerRevisionAndPurePaintWithoutLayoutFeedback() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.SHAPE), spec(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst(); var b = runtime.root().children().getLast();
            var consumer = identity(b);
            var ref = runtime.componentGeometry(identity(a));
            var width = runtime.componentGeometryInput(consumer, ref, WIDTH);
            var x = runtime.componentGeometryInput(consumer, ref, X);
            var wCell = consumer.state(width); var xCell = consumer.state(x);
            runtime.bindComponentScalar(consumer, fraction(width), RUNTIME_OPACITY);
            assertFalse(wCell.isAvailable());
            assertEquals(0, runtime.flushComponentStateBindings());
            assign(a, 2, 40);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.4f, opacity(b));
            long wr = wCell.revision(), xr = xCell.revision();
            assign(a, 4, 40);
            assertEquals(wr, wCell.revision()); assertTrue(xCell.revision() > xr);
            assertEquals(0, runtime.flushGeometryPaintBindings());
            assign(a, 4, 60);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.6f, opacity(b));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentScalar(consumer, width, INTRINSIC_WIDTH));
        } finally { runtime.releaseDocument(); }
    }

    @Test void compatibleSourceReplacementAndRetirementFenceActiveBranches() {
        var runtime = new UiRuntime();
        try {
            var aSpec = spec(A, UiNodeType.SHAPE); var bSpec = spec(B, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(aSpec, bSpec));
            var a = runtime.root().children().getFirst(); var b = runtime.root().children().getLast();
            var source = identity(a); var consumer = identity(b); var ref = runtime.componentGeometry(source);
            var key = runtime.componentGeometryInput(consumer, ref, WIDTH);
            var cell = consumer.state(key); var flag = booleanState(true);
            var selected = selectDoubleState(flag, fraction(key), doubleState(.25));
            runtime.bindComponentScalar(consumer, selected, RUNTIME_OPACITY);
            runtime.flushComponentStateBindings(); assign(a, 0, 20);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.2f, opacity(b));
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.IMAGE), bSpec));
            var replacement = runtime.root().children().getFirst();
            assertSame(source, identity(replacement)); assertFalse(cell.isAvailable());
            runtime.flushComponentStateBindings(); assign(a, 0, 99);
            assertFalse(cell.isAvailable());
            assign(replacement, 0, 70);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.7f, opacity(b));
            runtime.setTree(UiNodeSpec.root(bSpec));
            assertFalse(cell.isAvailable()); assertFalse(ref.isAvailable());
            assertThrows(IllegalStateException.class, cell::get);
            runtime.flushComponentStateBindings();
            consumer.state(flag).set(false);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.25f, opacity(runtime.root().children().getFirst()));
        } finally { runtime.releaseDocument(); }
    }

    @Test void unavailableGeometryRestoresLastPublicationInReplacedConsumerStorage() {
        var runtime = new UiRuntime();
        try {
            var aSpec = spec(A, UiNodeType.SHAPE);
            var bSpec = spec(B, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(aSpec, bSpec));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var source = identity(a);
            var consumer = identity(b);
            var key = runtime.componentGeometryInput(consumer, runtime.componentGeometry(source), WIDTH);
            var cell = consumer.state(key);
            runtime.bindComponentScalar(consumer, fraction(key), RUNTIME_OPACITY);
            runtime.flushComponentStateBindings();
            assign(a, 0, 40);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.4f, opacity(b));

            var changed = UiNodeSpec.fromDetachedSnapshot(B, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .9f, "intrinsicWidth", 1f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.IMAGE), changed));
            var replacement = runtime.root().children().getFirst();
            assertSame(source, identity(replacement));
            assertSame(b, runtime.root().children().getLast());
            assertFalse(cell.isAvailable());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(.4f, opacity(b));
            assertEquals(0, runtime.flushComponentStateBindings());
            assertFalse(cell.isAvailable());
            assign(replacement, 0, 40);
            assertEquals(0, runtime.flushGeometryPaintBindings());
            assign(replacement, 0, 70);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.7f, opacity(b));
        } finally { runtime.releaseDocument(); }
    }

    @Test void unavailableGeometryBeforeFirstPublicationRetainsAuthoredFallback() {
        var runtime = new UiRuntime();
        try {
            var aSpec = spec(A, UiNodeType.SHAPE);
            runtime.setTree(UiNodeSpec.root(aSpec, spec(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst();
            var b = runtime.root().children().getLast();
            var consumer = identity(b);
            var key = runtime.componentGeometryInput(consumer, runtime.componentGeometry(identity(a)), WIDTH);
            runtime.bindComponentScalar(consumer, fraction(key), RUNTIME_OPACITY);
            var changed = UiNodeSpec.fromDetachedSnapshot(B, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .9f, "intrinsicWidth", 1f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
            runtime.setTree(UiNodeSpec.root(aSpec, changed));
            assertFalse(consumer.state(key).isAvailable());
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(.9f, opacity(b));
            assign(a, 0, 70);
            assertEquals(1, runtime.flushGeometryPaintBindings());
            assertEquals(.7f, opacity(b));
        } finally { runtime.releaseDocument(); }
    }

    @Test void admissionRejectsForeignDocumentAndReuseByAnotherOwner() {
        var runtime = new UiRuntime(); var other = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.SHAPE), spec(B, UiNodeType.SHAPE)));
            other.setTree(spec(A, UiNodeType.SHAPE));
            var a = identity(runtime.root().children().getFirst());
            var b = identity(runtime.root().children().getLast());
            var ref = runtime.componentGeometry(a);
            var foreign = identity(other.root());
            assertThrows(IllegalArgumentException.class, () -> other.componentGeometryInput(foreign, ref, WIDTH));
            var key = runtime.componentGeometryInput(b, ref, WIDTH);
            assertThrows(IllegalArgumentException.class, () -> a.state(key));
            assertNotNull(b.state(key));
        } finally { runtime.releaseDocument(); other.releaseDocument(); }
    }

    @Test void explicitScopeCloseDetachesBothDirections() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(spec(A, UiNodeType.SHAPE), spec(B, UiNodeType.SHAPE)));
            var a = runtime.root().children().getFirst(); var b = runtime.root().children().getLast();
            var source = identity(a); var consumer = identity(b);
            var ref = runtime.componentGeometry(source);
            var key = runtime.componentGeometryInput(consumer, ref, WIDTH);
            var cell = consumer.state(key);
            assign(a, 0, 10); assertTrue(cell.isAvailable());
            consumer.owner().close();
            assign(a, 0, 20); // no call into the closed consumer
            assertEquals(20f, ref.layoutBounds().width());
            source.owner().close();
            assertFalse(ref.isAvailable());
            assertThrows(IllegalStateException.class, ref::layoutBounds);
        } finally { runtime.releaseDocument(); }
    }
}
