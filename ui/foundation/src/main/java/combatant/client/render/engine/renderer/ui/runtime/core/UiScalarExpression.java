/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

import java.util.Arrays;
import java.util.Objects;

/** Immutable, bounded finite-double expression with one or two homogeneous outputs. Operands reference earlier registers.
 * This is a scalar arithmetic program, not a general scripting VM. All instructions are live;
 * conditional evaluation remains in the retained component graph, outside this program.
 */
public final class UiScalarExpression {
    public static final int INPUT = 0, CONSTANT = 1, NEGATE = 2, ABS = 3,
            ADD = 4, SUBTRACT = 5, MULTIPLY = 6, DIVIDE = 7, MIN = 8, MAX = 9,
            CLAMP = 10, LERP = 11, SMOOTHSTEP = 12;
    public static final int MAX_INPUTS = 32, MAX_INSTRUCTIONS = 256;

    /** Canonical units, not conversion rules. Relative lengths need a separate geometry context. */
    public enum Unit { SCALAR, LOGICAL_PX, RADIANS, SECONDS }

    /** Cold declaration only. Unused operands must be -1; only constants declare a unit. */
    public record Instruction(int opcode, int a, int b, int c, double constant, Unit unit) {
        public Instruction(int opcode, int a, int b, int c, double constant) {
            this(opcode, a, b, c, constant, Unit.SCALAR);
        }
        public static Instruction input(int index) { return new Instruction(INPUT, index, -1, -1, 0); }
        public static Instruction constant(double value) { return constant(value, Unit.SCALAR); }
        public static Instruction constant(double value, Unit unit) {
            return new Instruction(CONSTANT, -1, -1, -1, value, unit);
        }
        public static Instruction unary(int opcode, int a) { return new Instruction(opcode, a, -1, -1, 0); }
        public static Instruction binary(int opcode, int a, int b) { return new Instruction(opcode, a, b, -1, 0); }
        public static Instruction ternary(int opcode, int a, int b, int c) {
            return new Instruction(opcode, a, b, c, 0);
        }
    }

    private final int inputCount;
    private final Unit[] inputUnits;
    private final Unit resultUnit;
    private final int firstOutput; // -1 for a scalar; the final register is always the last output.
    private final byte[] opcodes;
    private final int[] a, b, c;
    private final double[] constants;

    private UiScalarExpression(Unit[] inputUnits, Instruction[] instructions, int firstOutput) {
        this.firstOutput = firstOutput;
        this.inputUnits = inputUnits;
        this.inputCount = inputUnits.length;
        int size = instructions.length;
        opcodes = new byte[size];
        a = new int[size]; b = new int[size]; c = new int[size];
        constants = new double[size];
        boolean[] usedInputs = new boolean[inputCount];
        Unit[] units = new Unit[size];
        for (int i = 0; i < size; i++) {
            Instruction instruction = Objects.requireNonNull(instructions[i], "instruction");
            int opcode = instruction.opcode();
            int arity = switch (opcode) {
                case INPUT, CONSTANT -> 0;
                case NEGATE, ABS -> 1;
                case ADD, SUBTRACT, MULTIPLY, DIVIDE, MIN, MAX -> 2;
                case CLAMP, LERP, SMOOTHSTEP -> 3;
                default -> throw invalid(i, "unknown opcode");
            };
            if (opcode == INPUT) {
                if (instruction.a() < 0 || instruction.a() >= inputCount) throw invalid(i, "input index");
                usedInputs[instruction.a()] = true;
            } else checkOperand(i, instruction.a(), arity >= 1);
            checkOperand(i, instruction.b(), arity >= 2);
            checkOperand(i, instruction.c(), arity >= 3);
            if (opcode == CONSTANT) finite(i, instruction.constant());
            else if (instruction.constant() != 0.0) throw invalid(i, "unexpected literal");
            if (instruction.unit() == null || (opcode != CONSTANT && instruction.unit() != Unit.SCALAR))
                throw invalid(i, "unexpected literal unit");
            units[i] = inferUnit(i, instruction, units);
            opcodes[i] = (byte) opcode;
            a[i] = instruction.a(); b[i] = instruction.b(); c[i] = instruction.c();
            constants[i] = instruction.constant();
        }
        // Reject dead instructions/inputs instead of admitting hidden evaluation and dependencies.
        boolean[] live = new boolean[size];
        live[size - 1] = true;
        if (firstOutput >= 0) live[firstOutput] = true;
        for (int i = size - 1; i >= 0; i--) {
            if (!live[i]) throw invalid(i, "unused register");
            if (opcodes[i] != INPUT && a[i] >= 0) live[a[i]] = true;
            if (b[i] >= 0) live[b[i]] = true;
            if (c[i] >= 0) live[c[i]] = true;
        }
        for (boolean used : usedInputs) if (!used) throw new IllegalArgumentException("Unused UI expression input");
        resultUnit = units[size - 1];
        if (firstOutput >= 0) sameUnit(firstOutput, units[firstOutput], resultUnit);
    }

    private Unit inferUnit(int i, Instruction instruction, Unit[] units) {
        int x = instruction.a(), y = instruction.b(), z = instruction.c();
        return switch (instruction.opcode()) {
            case INPUT -> inputUnits[x];
            case CONSTANT -> instruction.unit();
            case NEGATE, ABS -> units[x];
            case ADD, SUBTRACT, MIN, MAX -> sameUnit(i, units[x], units[y]);
            case MULTIPLY -> {
                if (units[x] == Unit.SCALAR) yield units[y];
                if (units[y] == Unit.SCALAR) yield units[x];
                throw invalid(i, "compound product unit is unsupported");
            }
            case DIVIDE -> {
                if (units[y] == Unit.SCALAR) yield units[x];
                sameUnit(i, units[x], units[y]);
                yield Unit.SCALAR;
            }
            case CLAMP -> sameUnit(i, sameUnit(i, units[x], units[y]), units[z]);
            case LERP -> {
                sameUnit(i, units[z], Unit.SCALAR);
                yield sameUnit(i, units[x], units[y]);
            }
            case SMOOTHSTEP -> {
                sameUnit(i, sameUnit(i, units[x], units[y]), units[z]);
                yield Unit.SCALAR;
            }
            default -> throw new AssertionError("Unvalidated UI expression opcode");
        };
    }

    private static Unit sameUnit(int i, Unit first, Unit second) {
        if (first != second) throw invalid(i, "incompatible units: " + first + " and " + second);
        return first;
    }

    public static UiScalarExpression compile(int inputCount, Instruction... instructions) {
        if (inputCount < 0 || inputCount > MAX_INPUTS) throw new IllegalArgumentException("UI expression capacity");
        Unit[] units = new Unit[inputCount];
        Arrays.fill(units, Unit.SCALAR);
        return compile(units, instructions);
    }

    public static UiScalarExpression compile(Unit[] inputUnits, Instruction... instructions) {
        return compileOutputs(inputUnits, -1, instructions);
    }

    /** The first lane selects any register; the second lane is the final register.
     * Both lanes may refer to the same register. All instructions must feed at least one output.
     */
    public static UiScalarExpression compilePair(Unit[] inputUnits, int firstOutput, Instruction... instructions) {
        if (firstOutput < 0) throw new IllegalArgumentException("UI expression first output index");
        return compileOutputs(inputUnits, firstOutput, instructions);
    }

    private static UiScalarExpression compileOutputs(Unit[] inputUnits, int firstOutput, Instruction[] instructions) {
        Objects.requireNonNull(inputUnits, "input units");
        Objects.requireNonNull(instructions, "instructions");
        if (inputUnits.length > MAX_INPUTS || instructions.length == 0
                || instructions.length > MAX_INSTRUCTIONS) throw new IllegalArgumentException("UI expression capacity");
        Unit[] units = inputUnits.clone();
        for (Unit unit : units) Objects.requireNonNull(unit, "input unit");
        if (firstOutput >= instructions.length) throw new IllegalArgumentException("UI expression first output index");
        return new UiScalarExpression(units, instructions.clone(), firstOutput);
    }

    public int inputCount() { return inputCount; }
    public int registerCount() { return opcodes.length; }
    public Unit inputUnit(int index) { return inputUnits[index]; }
    public Unit resultUnit() { return resultUnit; }
    public boolean isPair() { return firstOutput >= 0; }

    /** Owner-provided reusable scratch, never retained by the shared definition. */
    double evaluate(double[] inputs, double[] scratch) {
        if (isPair()) throw new IllegalArgumentException("Pair expression requires two-output execution");
        execute(inputs, scratch);
        return lastResult(scratch);
    }

    double firstResult(double[] scratch) {
        if (!isPair()) throw new IllegalStateException("Scalar expression has no first lane");
        return scratch[firstOutput];
    }

    double lastResult(double[] scratch) { return scratch[opcodes.length - 1]; }

    /** Evaluate the entire validated program once, before publishing any output. */
    void execute(double[] inputs, double[] scratch) {
        if (inputs.length != inputCount || scratch.length != opcodes.length || inputs == scratch)
            throw new IllegalArgumentException("UI expression storage mismatch");
        for (int i = 0; i < opcodes.length; i++) {
            double value = switch (opcodes[i]) {
                case INPUT -> inputs[a[i]];
                case CONSTANT -> constants[i];
                case NEGATE -> -scratch[a[i]];
                case ABS -> Math.abs(scratch[a[i]]);
                case ADD -> scratch[a[i]] + scratch[b[i]];
                case SUBTRACT -> scratch[a[i]] - scratch[b[i]];
                case MULTIPLY -> scratch[a[i]] * scratch[b[i]];
                case DIVIDE -> scratch[a[i]] / scratch[b[i]];
                case MIN -> Math.min(scratch[a[i]], scratch[b[i]]);
                case MAX -> Math.max(scratch[a[i]], scratch[b[i]]);
                case CLAMP -> clamp(i, scratch[a[i]], scratch[b[i]], scratch[c[i]]);
                case LERP -> ScalarInterpolation.lerp(scratch[a[i]], scratch[b[i]], scratch[c[i]]);
                case SMOOTHSTEP -> smoothstep(i, scratch[a[i]], scratch[b[i]], scratch[c[i]]);
                default -> throw new AssertionError("Unvalidated UI expression opcode");
            };
            scratch[i] = finite(i, value);
        }
    }

    private static double clamp(int i, double value, double lower, double upper) {
        if (lower > upper) throw invalid(i, "reversed clamp bounds");
        return ScalarInterpolation.clampIeee(value, lower, upper);
    }

    /** Ordered edges; endpoints are exact. Reject overflow in the interior normalization. */
    private static double smoothstep(int i, double lower, double upper, double value) {
        if (!(lower < upper)) throw invalid(i, "unordered smoothstep edges");
        if (value <= lower) return 0;
        if (value >= upper) return 1;
        double t = finite(i, value - lower) / finite(i, upper - lower);
        return t * t * (3 - 2 * t);
    }

    private static void checkOperand(int i, int operand, boolean used) {
        if (used ? operand < 0 || operand >= i : operand != -1) throw invalid(i, "register operand");
    }

    private static double finite(int i, double value) {
        if (!Double.isFinite(value)) throw invalid(i, "non-finite value");
        return value;
    }

    private static IllegalArgumentException invalid(int i, String reason) {
        return new IllegalArgumentException("UI scalar expression register " + i + ": " + reason);
    }
}
