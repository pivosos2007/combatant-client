/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScalarExpressionTest {
    private static final String KEY = "@component:5:Outer:1:a:";
    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("opacity", 0f, "intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
        return runtime;
    }

    private static double evaluate(UiScalarExpression program, double... values) {
        return program.evaluate(values, new double[program.registerCount()]);
    }

    @Test void arithmeticUsesValidatedRegistersAndSharedInterpolation() {
        var program = compile(1, input(0), constant(0), constant(10),
                ternary(CLAMP, 0, 1, 2), binary(DIVIDE, 3, 2),
                constant(20), constant(40), ternary(LERP, 5, 6, 4));
        assertEquals(20, evaluate(program, -1));
        assertEquals(30, evaluate(program, 5));
        assertEquals(40, evaluate(program, 100));
        var curve = compile(1, constant(0), constant(1), input(0), ternary(SMOOTHSTEP, 0, 1, 2));
        assertEquals(0, evaluate(curve, -1));
        assertEquals(.15625, evaluate(curve, .25));
        assertEquals(1, evaluate(curve, 2));
        var extremes = compile(0, constant(-Double.MAX_VALUE), constant(Double.MAX_VALUE),
                constant(.5), ternary(LERP, 0, 1, 2));
        assertEquals(0, evaluate(extremes));
    }

    @Test void declarationIsImmutableAndRejectsInvalidPrograms() {
        var source = new Instruction[]{input(0), unary(NEGATE, 0)};
        var program = compile(1, source);
        source[1] = unary(ABS, 0);
        assertEquals(-2, evaluate(program, 2));
        assertThrows(IllegalArgumentException.class, () -> compile(0));
        assertThrows(IllegalArgumentException.class, () -> compile(MAX_INPUTS + 1, constant(1)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, new Instruction[MAX_INSTRUCTIONS + 1]));
        assertThrows(IllegalArgumentException.class, () -> compile(0, unary(NEGATE, 0)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, unary(ABS, 1), constant(1)));
        assertThrows(IllegalArgumentException.class, () -> compile(1, input(1)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, unary(255, -1)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, constant(Double.NaN)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, constant(1), constant(2)));
        assertThrows(IllegalArgumentException.class, () -> compile(2, input(0)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, new Instruction(CONSTANT, 0, -1, -1, 1)));
        assertThrows(IllegalArgumentException.class, () -> program.evaluate(new double[1], new double[1]));
    }

    @Test void finiteExecutionRejectsBadInputsAndBounds() {
        var div = compile(2, input(0), input(1), binary(DIVIDE, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> evaluate(div, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> evaluate(div, Double.POSITIVE_INFINITY, 1));
        var mul = compile(1, input(0), binary(MULTIPLY, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> evaluate(mul, Double.MAX_VALUE));
        var clamp = compile(0, constant(1), constant(3), constant(2), ternary(CLAMP, 0, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> evaluate(clamp));
        var curve = compile(0, constant(2), constant(2), constant(2), ternary(SMOOTHSTEP, 0, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> evaluate(curve));
    }

    @Test void retainedProgramUsesSamePublicationQueueAndSuppressesEqualOutput() {
        var input = UiComponentIdentity.doubleState(2);
        var unrelated = UiComponentIdentity.doubleState(0);
        var program = compile(1, input(0), unary(ABS, 0));
        var key = UiComponentIdentity.scalarExpressionState(program, List.of(input));
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            var cell = c.state(key);
            runtime.bindComponentDouble(c, key, "opacity", v -> v);
            assertEquals(1, runtime.flushComponentStateBindings());
            long revision = cell.revision();
            c.state(unrelated).set(1);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(input).set(-2);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(revision, cell.revision());
            c.state(input).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(revision + 1, cell.revision());
            assertEquals(4f, runtime.root().props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void failureDoesNotPublishAndConditionalRouteCanRecover() {
        var enabled = UiComponentIdentity.booleanState(false);
        var denominator = UiComponentIdentity.doubleState(0);
        var fallback = UiComponentIdentity.doubleState(2);
        var quotient = UiComponentIdentity.scalarExpressionState(
                compile(1, constant(8), input(0), binary(DIVIDE, 0, 1)), List.of(denominator));
        var selected = UiComponentIdentity.selectDoubleState(enabled, quotient, fallback);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, selected, "intrinsicWidth", v -> v);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(enabled).set(true);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(2f, runtime.root().props().number("intrinsicWidth", -1));
            c.state(fallback).set(5);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(denominator).set(2);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(4f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidCompiledScalarRetainsLastPublicationAcrossStorageReplacement() {
        var denominator = UiComponentIdentity.doubleState(2);
        var quotient = UiComponentIdentity.scalarExpressionState(
                compile(1, constant(8, Unit.LOGICAL_PX), input(0), binary(DIVIDE, 0, 1)), List.of(denominator));
        var runtime = runtime();
        try {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindComponentScalar(component, quotient, UiScalarProperty.INTRINSIC_WIDTH);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            // A different authored fallback replaces the native storage while the program is invalid.
            component.state(denominator).set(0);
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("opacity", 0f, "intrinsicWidth", 3f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            assertSame(node, runtime.root());
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertTrue(writer.isActive());
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            assertEquals(0, runtime.flushComponentStateBindings());
            // Recovery to the same output remains clean; a later unequal output publishes normally.
            component.state(denominator).set(2);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            component.state(denominator).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void transferredScalarRestoresLastPublicationWhenFirstEvaluationFailsAfterRebind() {
        var divisor = UiComponentIdentity.doubleState(2);
        var original = compile(new Unit[0], constant(4, Unit.LOGICAL_PX));
        var replacement = compile(new Unit[]{Unit.SCALAR}, constant(12, Unit.LOGICAL_PX),
                input(0), binary(DIVIDE, 0, 1));
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component, original, List.of(),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            var successor = writer.reserveScopedReplacement(replacement, List.of(divisor), after);
            writer.commitReservedReplacement(successor);
            assertFalse(writer.isActive());
            assertTrue(successor.isActive());
            component.state(divisor).set(0);
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("opacity", 0f, "intrinsicWidth", 3f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            assertSame(node, runtime.root());
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            assertEquals(0, runtime.flushComponentStateBindings());
            component.state(divisor).set(3);
            assertEquals(0, runtime.flushComponentStateBindings());
            component.state(divisor).set(2);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(6f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void transferBeforeFirstPublicationDoesNotInventLastGoodOutput() {
        var divisor = UiComponentIdentity.doubleState(2);
        var original = compile(new Unit[0], constant(4, Unit.LOGICAL_PX));
        var replacement = compile(new Unit[]{Unit.SCALAR}, constant(12, Unit.LOGICAL_PX),
                input(0), binary(DIVIDE, 0, 1));
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component, original, List.of(),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            var successor = writer.reserveScopedReplacement(replacement, List.of(divisor), after);
            writer.commitReservedReplacement(successor);
            component.state(divisor).set(0);
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(Map.of("opacity", 0f, "intrinsicWidth", 3f)),
                    UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of()));
            assertThrows(IllegalArgumentException.class, runtime::flushComponentStateBindings);
            assertEquals(3f, node.props().number("intrinsicWidth", -1));
            component.state(divisor).set(2);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(6f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidDestinationAfterPreparationDoesNotRetirePredecessor() {
        var divisor = UiComponentIdentity.doubleState(2);
        var original = compile(new Unit[]{Unit.SCALAR}, constant(8, Unit.LOGICAL_PX),
                input(0), binary(DIVIDE, 0, 1));
        var replacement = compile(new Unit[0], constant(9, Unit.LOGICAL_PX));
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component, original, List.of(divisor),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            assertEquals(1, runtime.flushComponentStateBindings());
            var successor = writer.reserveScopedReplacement(replacement, List.of(), after);
            writer.prepareReservedReplacement(successor);
            long revision = runtime.treeRevision();
            node.setProps(new UiProps(Map.of("opacity", 0f)));
            assertEquals(revision, runtime.treeRevision());
            assertFalse(node.props().get("intrinsicWidth") instanceof Float);
            assertThrows(IllegalArgumentException.class, () -> writer.commitReservedReplacement(successor));
            assertTrue(writer.isActive());
            assertFalse(successor.isActive());
            successor.close();
            node.setProps(new UiProps(Map.of("opacity", 0f, "intrinsicWidth", 1f)));
            component.state(divisor).set(4);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(2f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void compatibleStorageReplacementAfterPreparationAllowsTransfer() {
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component,
                    compile(new Unit[0], constant(4, Unit.LOGICAL_PX)), List.of(),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            assertEquals(1, runtime.flushComponentStateBindings());
            var successor = writer.reserveScopedReplacement(
                    compile(new Unit[0], constant(9, Unit.LOGICAL_PX)), List.of(), after);
            writer.prepareReservedReplacement(successor);
            long revision = runtime.treeRevision();
            node.setProps(new UiProps(Map.of("opacity", 0f, "intrinsicWidth", 3f)));
            assertEquals(revision, runtime.treeRevision());
            writer.commitReservedReplacement(successor);
            assertFalse(writer.isActive());
            assertTrue(successor.isActive());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(9f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void preparedTransferRejectsStateChangeBeforeRetiringPredecessor() {
        var divisor = UiComponentIdentity.doubleState(2);
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component,
                    compile(new Unit[0], constant(4, Unit.LOGICAL_PX)), List.of(),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            assertEquals(1, runtime.flushComponentStateBindings());
            var successor = writer.reserveScopedReplacement(compile(new Unit[]{Unit.SCALAR},
                    constant(12, Unit.LOGICAL_PX), input(0), binary(DIVIDE, 0, 1)), List.of(divisor), after);
            var transfer = writer.prepareReservedReplacement(successor);
            component.state(divisor).set(0);
            assertThrows(IllegalStateException.class, transfer::commit);
            assertTrue(writer.isActive());
            assertFalse(successor.isActive());
            assertEquals(4f, node.props().number("intrinsicWidth", -1));
            component.state(divisor).set(2);
            var retry = writer.prepareReservedReplacement(successor);
            retry.commit();
            assertThrows(IllegalStateException.class, retry::commit);
            assertFalse(writer.isActive());
            assertTrue(successor.isActive());
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(6f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void preparedTransferRejectsInterveningDrainWithoutLosingLiveWriter() {
        var runtime = runtime();
        try (var before = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var after = new OwnerScope(UiScalarExpressionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var writer = runtime.bindScopedComponentScalar(component,
                    compile(new Unit[0], constant(4, Unit.LOGICAL_PX)), List.of(),
                    UiScalarProperty.INTRINSIC_WIDTH, before);
            assertEquals(1, runtime.flushComponentStateBindings());
            var successor = writer.reserveScopedReplacement(
                    compile(new Unit[0], constant(9, Unit.LOGICAL_PX)), List.of(), after);
            var transfer = writer.prepareReservedReplacement(successor);
            assertEquals(0, runtime.flushComponentStateBindings());
            assertThrows(IllegalStateException.class, transfer::commit);
            assertTrue(writer.isActive());
            assertFalse(successor.isActive());
            writer.prepareReservedReplacement(successor).commit();
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(9f, node.props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void constantBranchStillReindexesWhenSelectorChanges() {
        var flag = UiComponentIdentity.booleanState(false);
        var variable = UiComponentIdentity.doubleState(2);
        var constantBranch = UiComponentIdentity.scalarExpressionState(compile(0, constant(2)), List.of());
        var selected = UiComponentIdentity.selectDoubleState(flag, variable, constantBranch);
        var runtime = runtime();
        try {
            var c = runtime.root().componentIdentities().getFirst();
            runtime.bindComponentDouble(c, selected, "opacity", v -> v);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertArrayEquals(new UiComponentIdentity.Cell[]{c.state(flag)}, c.state(selected).publicationInputs());
            c.state(flag).set(true);
            assertEquals(0, runtime.flushComponentStateBindings());
            c.state(variable).set(5);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(5f, runtime.root().props().number("opacity", -1));
            c.state(flag).set(false);
            assertEquals(1, runtime.flushComponentStateBindings());
            c.state(variable).set(7);
            assertEquals(0, runtime.flushComponentStateBindings());
        } finally { runtime.releaseDocument(); }
    }

    @Test void sharedDefinitionHasIndependentInstanceScratchAndState() {
        var input = UiComponentIdentity.doubleState(2);
        var key = UiComponentIdentity.scalarExpressionState(compile(1, input(0), binary(MULTIPLY, 0, 0)), List.of(input));
        var first = runtime(); var second = runtime();
        try {
            var a = first.root().componentIdentities().getFirst();
            var b = second.root().componentIdentities().getFirst();
            var retired = a.state(key);
            assertEquals(4, retired.get());
            a.state(input).set(3);
            assertEquals(9, retired.get());
            assertEquals(4, b.state(key).get());
            first.releaseDocument();
            assertThrows(IllegalStateException.class, retired::get);
            assertEquals(4, b.state(key).get());
        } finally { first.releaseDocument(); second.releaseDocument(); }
    }
}
