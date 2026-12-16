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

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScalarExpressionUnitsTest {
    private static UiRuntime runtime() {
        var runtime = new UiRuntime();
        runtime.setTree(new UiNodeSpec("@component:4:Test:1:a:", UiNodeType.SHAPE,
                UiProps.of("intrinsicWidth", 1f), UiStyle.DEFAULT, "", List.of()));
        return runtime;
    }

    private static double evaluate(UiScalarExpression expression, double... values) {
        return expression.evaluate(values, new double[expression.registerCount()]);
    }

    @Test void compatibleOperationsInferCanonicalUnits() {
        var sum = compile(new Unit[]{LOGICAL_PX}, input(0), constant(2, LOGICAL_PX), binary(ADD, 0, 1));
        assertEquals(LOGICAL_PX, sum.resultUnit());
        assertEquals(5, evaluate(sum, 3));
        var scaled = compile(new Unit[]{RADIANS}, input(0), constant(2), binary(MULTIPLY, 1, 0));
        assertEquals(RADIANS, scaled.resultUnit());
        assertEquals(6, evaluate(scaled, 3));
        var ratio = compile(new Unit[]{SECONDS}, input(0), constant(2, SECONDS), binary(DIVIDE, 0, 1));
        assertEquals(SCALAR, ratio.resultUnit());
        assertEquals(0.5, evaluate(ratio, 1));
        var divided = compile(new Unit[]{SECONDS}, input(0), constant(2), binary(DIVIDE, 0, 1));
        assertEquals(SECONDS, divided.resultUnit());
        assertEquals(3, evaluate(divided, 6));
    }

    @Test void incompatibleArithmeticAndUnexpectedUnitMetadataAreRejected() {
        for (int opcode : new int[]{ADD, SUBTRACT, MIN, MAX, MULTIPLY, DIVIDE}) {
            assertThrows(IllegalArgumentException.class, () -> compile(new Unit[]{LOGICAL_PX, SECONDS},
                    input(0), input(1), binary(opcode, 0, 1)));
        }
        assertThrows(IllegalArgumentException.class, () -> compile(new Unit[]{SECONDS}, input(0),
                new Instruction(NEGATE, 0, -1, -1, 0, LOGICAL_PX)));
        assertThrows(IllegalArgumentException.class, () -> compile(0, constant(1, null)));
        assertThrows(NullPointerException.class, () -> compile(new Unit[]{null}, input(0)));
    }

    @Test void clampLerpAndSmoothstepEnforceAllOperandUnits() {
        var lerp = compile(0, constant(10, LOGICAL_PX), constant(20, LOGICAL_PX), constant(.25), ternary(LERP, 0, 1, 2));
        assertEquals(LOGICAL_PX, lerp.resultUnit());
        assertEquals(12.5, evaluate(lerp));
        var smooth = compile(0, constant(0, SECONDS), constant(2, SECONDS), constant(1, SECONDS), ternary(SMOOTHSTEP, 0, 1, 2));
        assertEquals(SCALAR, smooth.resultUnit());
        assertEquals(.5, evaluate(smooth));
        var clamp = compile(0, constant(8, RADIANS), constant(0, RADIANS), constant(4, RADIANS), ternary(CLAMP, 0, 1, 2));
        assertEquals(RADIANS, clamp.resultUnit());
        assertEquals(4, evaluate(clamp));
        for (int opcode : new int[]{CLAMP, LERP, SMOOTHSTEP}) {
            assertThrows(IllegalArgumentException.class, () -> compile(0, constant(0, LOGICAL_PX),
                    constant(2, LOGICAL_PX), constant(1, SECONDS), ternary(opcode, 0, 1, 2)));
        }
    }

    @Test void unitDefinitionsAreDetachedAndLegacyProgramsRemainScalar() {
        Unit[] inputs = {LOGICAL_PX};
        var program = compile(inputs, input(0));
        inputs[0] = SECONDS;
        assertEquals(LOGICAL_PX, program.inputUnit(0));
        assertEquals(LOGICAL_PX, program.resultUnit());
        assertEquals(SCALAR, compile(1, input(0)).resultUnit());
        assertEquals(SCALAR, compile(0, new Instruction(CONSTANT, -1, -1, -1, 4)).resultUnit());
    }

    @Test void retainedProgramsCheckSourceAndBranchUnitsBeforeEvaluation() {
        var width = UiComponentIdentity.doubleState(10, LOGICAL_PX);
        var time = UiComponentIdentity.doubleState(1, SECONDS);
        var flag = UiComponentIdentity.booleanState(true);
        var program = compile(new Unit[]{LOGICAL_PX}, input(0), constant(2), binary(MULTIPLY, 0, 1));
        var correct = UiComponentIdentity.scalarExpressionState(program, List.of(width));
        var wrong = UiComponentIdentity.scalarExpressionState(program, List.of(time));
        var wrongBranch = UiComponentIdentity.selectDoubleState(flag, correct, time);
        var unchecked = UiComponentIdentity.derivedDoubleState(width, v -> v + 1);
        var runtime = runtime();
        try {
            var component = runtime.root().componentIdentities().getFirst();
            assertEquals(LOGICAL_PX, component.state(correct).unit());
            assertEquals(20, component.state(correct).get());
            assertThrows(IllegalArgumentException.class, () -> component.state(wrong));
            assertThrows(IllegalArgumentException.class, () -> component.state(wrongBranch));
            assertThrows(IllegalArgumentException.class, () -> component.state(unchecked));
            runtime.bindComponentScalar(component, correct, UiScalarProperty.INTRINSIC_WIDTH);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(20f, runtime.root().props().number("intrinsicWidth", -1));
            component.state(width).set(15);
            assertEquals(1, runtime.flushComponentStateBindings());
            assertEquals(30f, runtime.root().props().number("intrinsicWidth", -1));
        } finally { runtime.releaseDocument(); }
    }
}
