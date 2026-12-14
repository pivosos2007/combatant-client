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

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static org.junit.jupiter.api.Assertions.*;

class UiPairExpressionTest {
    private static UiRuntime runtime() {
        var r = new UiRuntime();
        r.setTree(new UiNodeSpec("@component:4:Test:1:a:", UiNodeType.SHAPE,
                new UiProps(Map.of("intrinsicWidth", 1f, "intrinsicHeight", 2f)), UiStyle.DEFAULT, "", List.of()));
        return r;
    }

    @Test void sharedRegistersComputeBothLanesWithCanonicalUnits() {
        var p = compilePair(new Unit[]{LOGICAL_PX, LOGICAL_PX, SCALAR}, 4,
                input(0), input(1), input(2), binary(ADD, 0, 1),
                binary(MULTIPLY, 3, 2), binary(MULTIPLY, 1, 2));
        var scratch = new double[p.registerCount()];
        p.execute(new double[]{10, 20, .5}, scratch);
        assertEquals(15, p.firstResult(scratch));
        assertEquals(10, p.lastResult(scratch));
        assertEquals(LOGICAL_PX, p.resultUnit());
        assertTrue(p.isPair());
        assertThrows(IllegalArgumentException.class, () -> p.evaluate(new double[]{10, 20, .5}, scratch));
    }

    @Test void rejectsBadOutputIndicesMixedUnitsAndDeadRegisters() {
        assertThrows(IllegalArgumentException.class, () -> compilePair(new Unit[0], -1, constant(1)));
        assertThrows(IllegalArgumentException.class, () -> compilePair(new Unit[0], 1, constant(1)));
        assertThrows(IllegalArgumentException.class, () -> compilePair(new Unit[0], 0,
                constant(1, LOGICAL_PX), constant(2, SECONDS)));
        assertThrows(IllegalArgumentException.class, () -> compilePair(new Unit[0], 0,
                constant(1), constant(2), constant(3)));
        var p = compilePair(new Unit[0], 0, constant(7));
        var scratch = new double[1];
        p.execute(new double[0], scratch);
        assertEquals(7, p.firstResult(scratch));
        assertEquals(7, p.lastResult(scratch));
        assertThrows(IllegalArgumentException.class, () -> UiComponentIdentity.scalarExpressionState(p, List.of()));
        assertThrows(IllegalArgumentException.class, () -> UiComponentIdentity.pairExpressionState(
                compile(0, constant(7)), List.of()));
    }

    @Test void pairSourcesScaleAndInterpolateThroughExistingSizeBinding() {
        var source = UiComponentIdentity.doublePairState(10, 20, LOGICAL_PX);
        var x = UiComponentIdentity.pairLaneState(source, 0);
        var y = UiComponentIdentity.pairLaneState(source, 1);
        var progress = UiComponentIdentity.doubleState(.5);
        var p = compilePair(new Unit[]{LOGICAL_PX, LOGICAL_PX, SCALAR}, 5,
                input(0), input(1), input(2), constant(2), binary(MULTIPLY, 0, 3),
                ternary(LERP, 0, 4, 2), binary(MULTIPLY, 1, 3), ternary(LERP, 1, 6, 2));
        var result = UiComponentIdentity.pairExpressionState(p, List.of(x, y, progress));
        var r = runtime();
        try {
            var c = r.root().componentIdentities().getFirst();
            r.bindComponentSize(c, result);
            assertEquals(1, r.flushComponentStateBindings());
            assertEquals(15f, r.root().props().number("intrinsicWidth", -1));
            assertEquals(30f, r.root().props().number("intrinsicHeight", -1));
            assertArrayEquals(new UiComponentIdentity.Cell[]{c.state(source), c.state(progress)},
                    c.state(result).publicationInputs());
            c.state(source).set(20, 40);
            assertEquals(1, r.flushComponentStateBindings());
            assertEquals(30f, r.root().props().number("intrinsicWidth", -1));
            assertEquals(60f, r.root().props().number("intrinsicHeight", -1));
            assertEquals(0, r.flushComponentStateBindings());
        } finally { r.releaseDocument(); }
    }

    @Test void laneRevisionDoesNotChangeWhenOnlyOtherLaneChanges() {
        var pair = UiComponentIdentity.doublePairState(10, 20, LOGICAL_PX);
        var x = UiComponentIdentity.pairLaneState(pair, 0);
        var y = UiComponentIdentity.pairLaneState(pair, 1);
        var r = runtime();
        try {
            var c = r.root().componentIdentities().getFirst();
            long rx = c.state(x).revision(), ry = c.state(y).revision();
            c.state(pair).set(10, 30);
            assertEquals(rx, c.state(x).revision());
            assertEquals(ry + 1, c.state(y).revision());
            assertEquals(30, c.state(y).get());
            assertEquals(LOGICAL_PX, c.state(y).unit());
            assertThrows(IllegalArgumentException.class, () -> UiComponentIdentity.pairLaneState(pair, 2));
        } finally { r.releaseDocument(); }
    }

    @Test void failingSecondOutputDoesNotPublishEitherLaneAndCanRecover() {
        var width = UiComponentIdentity.doubleState(10, LOGICAL_PX);
        var divisor = UiComponentIdentity.doubleState(2);
        var p = compilePair(new Unit[]{LOGICAL_PX, SCALAR}, 0, input(0), input(1), binary(DIVIDE, 0, 1));
        var pair = UiComponentIdentity.pairExpressionState(p, List.of(width, divisor));
        var r = runtime();
        try {
            var c = r.root().componentIdentities().getFirst();
            var binding = r.bindComponentSize(c, pair);
            assertTrue(binding.publish());
            long revision = c.state(pair).revision();
            c.state(width).set(40);
            c.state(divisor).set(0);
            assertThrows(IllegalArgumentException.class, binding::publish);
            assertEquals(10f, r.root().props().number("intrinsicWidth", -1));
            assertEquals(5f, r.root().props().number("intrinsicHeight", -1));
            c.state(divisor).set(4);
            assertTrue(binding.publish());
            assertEquals(revision + 1, c.state(pair).revision());
            assertEquals(40f, r.root().props().number("intrinsicWidth", -1));
            assertEquals(10f, r.root().props().number("intrinsicHeight", -1));
        } finally { r.releaseDocument(); }
    }

    @Test void invalidCompiledPairRestoresBothLanesAcrossStorageReplacement() {
        var width = UiComponentIdentity.doubleState(10, LOGICAL_PX);
        var divisor = UiComponentIdentity.doubleState(2);
        var program = compilePair(new Unit[]{LOGICAL_PX, SCALAR}, 0,
                input(0), input(1), binary(DIVIDE, 0, 1));
        var pair = UiComponentIdentity.pairExpressionState(program, List.of(width, divisor));
        var r = runtime();
        try {
            var node = r.root();
            var c = node.componentIdentities().getFirst();
            var binding = r.bindComponentSize(c, pair);
            assertTrue(binding.publish());
            c.state(width).set(40);
            c.state(divisor).set(0);
            r.setTree(UiNodeSpec.fromDetachedSnapshot(node.key(), UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("intrinsicWidth", 3f, "intrinsicHeight", 4f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            assertSame(node, r.root());
            assertThrows(IllegalArgumentException.class, binding::publish);
            assertTrue(binding.isActive());
            assertEquals(10f, node.props().number("intrinsicWidth", -1));
            assertEquals(5f, node.props().number("intrinsicHeight", -1));
            c.state(width).set(10);
            c.state(divisor).set(2);
            assertFalse(binding.publish());
            c.state(width).set(40);
            c.state(divisor).set(4);
            assertTrue(binding.publish());
            assertEquals(40f, node.props().number("intrinsicWidth", -1));
            assertEquals(10f, node.props().number("intrinsicHeight", -1));
            assertFalse(binding.publish());
        } finally { r.releaseDocument(); }
    }

    @Test void programScratchAndResultAreInstanceLocal() {
        var input = UiComponentIdentity.doubleState(5);
        var p = compilePair(new Unit[]{SCALAR}, 0, input(0), unary(NEGATE, 0));
        var key = UiComponentIdentity.pairExpressionState(p, List.of(input));
        var a = runtime(); var b = runtime();
        try {
            var ca = a.root().componentIdentities().getFirst();
            var cb = b.root().componentIdentities().getFirst();
            ca.state(input).set(9);
            assertEquals(9, ca.state(key).x());
            assertEquals(-9, ca.state(key).y());
            assertEquals(5, cb.state(key).x());
            assertEquals(-5, cb.state(key).y());
        } finally { a.releaseDocument(); b.releaseDocument(); }
    }
}
