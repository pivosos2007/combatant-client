/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Instruction;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.Unit;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Bounded detached scalar declaration. Decoded values contain no owner, native node, state key,
 * V8 handle or callback. This is a cold data contract over existing detached record/list values,
 * not a new binary transport. The native compiler remains the sole opcode validator.
 */
public final class UiScriptScalarDeclaration {
    /** Reserved component metadata; no native capability is serialized in this record. */
    public static final String METADATA_KEY = "nativeScalar";
    static final String SET_METADATA_KEY = "nativeScalars";
    private static final int MAX_LOCAL_ID_LENGTH = 128;

    /** Local declaration identity is scoped to the mounted source, never a native handle. */
    record NamedDeclaration(String localId, UiScriptScalarDeclaration descriptor) {
        NamedDeclaration {
            if (localId == null || localId.isBlank() || localId.length() > MAX_LOCAL_ID_LENGTH)
                throw invalid("local declaration identity");
            Objects.requireNonNull(descriptor);
        }
    }
    /** Native-only immutable lowering result; the metadata key is part of its contract. */
    private record CompiledSet(String metadataKey, List<NamedDeclaration> declarations) { }

    private record Input(int field, Unit unit) { }
    private final UiScalarProperty destination;
    private final List<Input> inputs;
    private final List<Instruction> instructions;
    private final UiScalarExpression program;

    private UiScriptScalarDeclaration(UiScalarProperty destination, List<Input> inputs,
                                      List<Instruction> instructions) {
        this.destination = destination;
        this.inputs = List.copyOf(inputs);
        this.instructions = List.copyOf(instructions);
        Unit[] units = new Unit[inputs.size()];
        for (int i = 0; i < units.length; i++) units[i] = inputs.get(i).unit();
        program = UiScalarExpression.compile(units, instructions.toArray(Instruction[]::new));
        if (program.resultUnit() != destination.unit()) throw invalid("destination unit");
    }

    /** Exact shape: {destination, inputs:[[field,unit],...], instructions:[[op,a,b,c,value,unit],...]}
     * Canonical units are scalar/px/rad/s; unused operands are -1. No coercion of strings or booleans.
     */
    public static UiScriptScalarDeclaration decode(Map<?, ?> descriptor) {
        if (descriptor == null || !descriptor.keySet().equals(Set.of("destination", "inputs", "instructions")))
            throw invalid("record shape");
        var destination = destination(descriptor.get("destination"));
        var inputRows = rows(descriptor.get("inputs"), UiScalarExpression.MAX_INPUTS, "inputs");
        var codeRows = rows(descriptor.get("instructions"), UiScalarExpression.MAX_INSTRUCTIONS, "instructions");
        var inputs = new ArrayList<Input>(inputRows.size());
        for (Object value : inputRows) {
            var row = row(value, 2);
            int field = integer(row.get(0));
            if (field < 0 || field >= 128) throw invalid("field index");
            inputs.add(new Input(field, unit(row.get(1))));
        }
        var instructions = new ArrayList<Instruction>(codeRows.size());
        for (Object value : codeRows) {
            var row = row(value, 6);
            instructions.add(new Instruction(integer(row.get(0)), integer(row.get(1)), integer(row.get(2)),
                    integer(row.get(3)), number(row.get(4)), unit(row.get(5))));
        }
        return new UiScriptScalarDeclaration(destination, inputs, instructions);
    }

    /** Decode an entire component before any authored slot is changed. The singleton
     * contract remains valid for the existing mounted.scalar.bind authoring API.
     * A collection is a nonempty array of exact {id, declaration} records.
     */
    static List<NamedDeclaration> decodeSet(Map<String, Object> metadata) {
        boolean singleton = metadata.containsKey(METADATA_KEY);
        if (singleton && metadata.containsKey(SET_METADATA_KEY)) throw invalid("mixed singleton and collection metadata");
        String key = singleton ? METADATA_KEY : SET_METADATA_KEY;
        if (!metadata.containsKey(key)) return List.of();
        Object raw = metadata.get(key);
        if (raw instanceof CompiledSet compiled) {
            if (!key.equals(compiled.metadataKey())) throw invalid("compiled declaration metadata key");
            return compiled.declarations();
        }
        if (singleton) {
            if (!(raw instanceof Map<?, ?> descriptor)) throw invalid("metadata shape");
            return List.of(new NamedDeclaration(METADATA_KEY, decode(descriptor)));
        }
        var entries = rows(raw, UiScalarProperty.values().length, "declaration count");
        if (entries.isEmpty()) throw invalid("empty declaration collection");
        var declarations = new ArrayList<NamedDeclaration>(entries.size());
        var ids = new HashSet<String>();
        var destinations = EnumSet.noneOf(UiScalarProperty.class);
        for (Object value : entries) {
            if (!(value instanceof Map<?, ?> entry) || !entry.keySet().equals(Set.of("id", "declaration"))
                    || !(entry.get("id") instanceof String id)
                    || !(entry.get("declaration") instanceof Map<?, ?> descriptor))
                throw invalid("named declaration shape");
            var named = new NamedDeclaration(id, decode(descriptor));
            if (!ids.add(named.localId()) || !destinations.add(named.descriptor().destination()))
                throw invalid("duplicate declaration identity or destination");
            declarations.add(named);
        }
        return List.copyOf(declarations);
    }

    private static boolean hasMetadata(Map<String, Object> metadata) {
        return metadata.containsKey(METADATA_KEY) || metadata.containsKey(SET_METADATA_KEY);
    }

    /** Lowers reserved metadata to immutable native programs and normalizes their fallback
     * slots. Validation of the complete set precedes any property mutation. The returned
     * metadata is for the detached native specification, not the script wire transport.
     */
    static Map<String, Object> prepareAuthoredSlot(Map<String, Object> metadata, Map<String, Object> props) {
        if (!hasMetadata(metadata)) return metadata;
        var declarations = decodeSet(metadata);
        float[] values = new float[declarations.size()];
        for (int i = 0; i < values.length; i++) {
            String property = declarations.get(i).descriptor().destination().property();
            if (props == null || !props.containsKey(property)) throw invalid("missing destination slot");
            double value = number(props.get(property));
            if (Math.abs(value) > Float.MAX_VALUE) throw invalid("destination outside float range");
            values[i] = (float) value;
        }
        String key = metadata.containsKey(METADATA_KEY) ? METADATA_KEY : SET_METADATA_KEY;
        Map<String, Object> lowered = metadata;
        if (!(metadata.get(key) instanceof CompiledSet)) {
            var copy = new LinkedHashMap<>(metadata);
            copy.put(key, new CompiledSet(key, declarations));
            lowered = Collections.unmodifiableMap(copy);
        }
        for (int i = 0; i < values.length; i++)
            props.put(declarations.get(i).descriptor().destination().property(), values[i]);
        return lowered;
    }

    /** Detached conversion validates the immediate target; the owner validates the complete path and source. */
    static void validateNestedKeys(List<UiNodeSpec> children) {
        for (var child : children) {
            if (!hasMetadata(child.metadata())) continue;
            if (!UiComponentIdentity.isSemanticKey(child.key())) throw invalid("nested scalar requires a component key");
            UiComponentIdentity.siblingKey(child.key());
        }
    }

    /** The existing singleton decoder is used by the A2-017 authoring contract. */
    static UiScriptScalarDeclaration decodeMetadata(Map<String, Object> metadata) {
        if (metadata.containsKey(SET_METADATA_KEY)) throw invalid("collection requires complete set decoding");
        if (!metadata.containsKey(METADATA_KEY)) return null;
        return decodeSet(metadata).getFirst().descriptor();
    }

    UiScalarProperty destination() { return destination; }
    UiScalarExpression program() { return program; }
    int[] inputFields() {
        int[] fields = new int[inputs.size()];
        for (int i = 0; i < fields.length; i++) fields[i] = inputs.get(i).field();
        return fields;
    }

    private static List<?> rows(Object value, int limit, String name) {
        if (!(value instanceof List<?> rows) || rows.size() > limit) throw invalid(name);
        return rows;
    }

    private static List<?> row(Object value, int size) {
        if (!(value instanceof List<?> row) || row.size() != size) throw invalid("row shape");
        return row;
    }

    private static int integer(Object value) {
        double number = number(value);
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE || number != Math.rint(number))
            throw invalid("integer");
        return (int) number;
    }

    private static double number(Object value) {
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer
                || value instanceof Long || value instanceof Float || value instanceof Double))
            throw invalid("primitive number");
        double number = ((Number) value).doubleValue();
        if (!Double.isFinite(number)) throw invalid("non-finite number");
        // Do not silently lose an exact integer transported as I64.
        if (value instanceof Long exact && (exact < -9007199254740991L || exact > 9007199254740991L))
            throw invalid("integer outside exact scalar range");
        return number;
    }

    private static UiScalarProperty destination(Object value) {
        if (!(value instanceof String name)) throw invalid("destination");
        return switch (name) {
            case "runtimeOpacity" -> UiScalarProperty.RUNTIME_OPACITY;
            case "intrinsicWidth" -> UiScalarProperty.INTRINSIC_WIDTH;
            case "intrinsicHeight" -> UiScalarProperty.INTRINSIC_HEIGHT;
            default -> throw invalid("destination");
        };
    }

    private static Unit unit(Object value) {
        if (!(value instanceof String name)) throw invalid("unit");
        return switch (name) {
            case "scalar" -> Unit.SCALAR;
            case "px" -> Unit.LOGICAL_PX;
            case "rad" -> Unit.RADIANS;
            case "s" -> Unit.SECONDS;
            default -> throw invalid("unit");
        };
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Invalid detached UI scalar declaration: " + reason);
    }

    @Override public boolean equals(Object other) {
        return other instanceof UiScriptScalarDeclaration declaration && destination == declaration.destination
                && inputs.equals(declaration.inputs) && instructions.equals(declaration.instructions);
    }

    @Override public int hashCode() {
        return 31 * (31 * destination.hashCode() + inputs.hashCode()) + instructions.hashCode();
    }
}
