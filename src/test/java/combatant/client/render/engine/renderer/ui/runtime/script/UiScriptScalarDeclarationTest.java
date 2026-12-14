/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.APPLIED;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptScalarDeclarationTest {
    private static final String A = "@component:3:Row:1:a:";
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> VALUE =
            UiComponentIdentity.doubleState(.2);
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.DoubleField("value", VALUE));

    private static Map<String, Object> descriptor(double multiplier) {
        return Map.of("destination", "runtimeOpacity", "inputs", List.of(List.of(0, "scalar")),
                "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"),
                        List.of(CONSTANT, -1, -1, -1, multiplier, "scalar"),
                        List.of(MULTIPLY, 0, 1, -1, 0, "scalar")));
    }

    private static UiNodeSpec root(UiNodeType kind) {
        return UiNodeSpec.fromDetachedSnapshot(A, kind,
                UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f)), UiStyle.DEFAULT,
                "", null, Map.of(), Map.of(), List.of());
    }

    private static OwnerScope sources() {
        var owner = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        new UiScriptSources().start(owner);
        return owner;
    }

    @Test void decodeCopiesMutableInputAndUsesStructuralEquality() {
        var rows = new ArrayList<Object>(List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"),
                List.of(CONSTANT, -1, -1, -1, 2, "scalar"), List.of(MULTIPLY, 0, 1, -1, 0, "scalar")));
        var decoded = UiScriptScalarDeclaration.decode(Map.of("destination", "runtimeOpacity",
                "inputs", List.of(List.of(0, "scalar")), "instructions", rows));
        rows.clear();
        assertEquals(decoded, UiScriptScalarDeclaration.decode(descriptor(2)));
        assertEquals(decoded.hashCode(), UiScriptScalarDeclaration.decode(descriptor(2)).hashCode());
        assertNotEquals(decoded, UiScriptScalarDeclaration.decode(descriptor(3)));
        var fields = decoded.inputFields();
        fields[0] = 99;
        assertEquals(0, decoded.inputFields()[0]);
    }

    @Test void rejectsMalformedAndNonFiniteWireValuesBeforeAdmission() {
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(Map.of()));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(descriptor(Double.NaN)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(Map.of(
                "destination", "runtimeOpacity", "inputs", List.of(),
                "instructions", List.of(List.of(999, -1, -1, -1, 0, "scalar")))));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(Map.of(
                "destination", "runtimeOpacity", "inputs", List.of(List.of("0", "scalar")),
                "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar")))));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(Map.of(
                "destination", "intrinsicWidth", "inputs", List.of(),
                "instructions", List.of(List.of(CONSTANT, -1, -1, -1, 3, "scalar")))));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decode(Map.of(
                "destination", "runtimeOpacity", "inputs", List.of(),
                "instructions", List.of(List.of(CONSTANT, -1, -1, -1, Long.MAX_VALUE, "scalar")))));
    }

    @Test void collectionDecoderRejectsAmbiguousShapesAndNormalizesFallbacksAtomically() {
        var fade = Map.of("id", "fade", "declaration", descriptor(2));
        var width = Map.of("id", "size", "declaration", Map.of("destination", "intrinsicWidth", "inputs", List.of(),
                "instructions", List.of(List.of(CONSTANT, -1, -1, -1, 24, "px"))));
        var metadata = Map.<String, Object>of("nativeScalars", List.of(fade, width));
        var values = new HashMap<String, Object>(Map.of("runtimeOpacity", 1, "intrinsicWidth", "bad", "other", 7));
        var before = Map.copyOf(values);
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.prepareAuthoredSlot(metadata, values));
        assertEquals(before, values);
        values.put("intrinsicWidth", 2);
        UiScriptScalarDeclaration.prepareAuthoredSlot(metadata, values);
        assertEquals(1f, values.get("runtimeOpacity"));
        assertEquals(2f, values.get("intrinsicWidth"));
        assertEquals(7, values.get("other"));
        var declarations = UiScriptScalarDeclaration.decodeSet(metadata);
        assertEquals(List.of("fade", "size"), declarations.stream().map(UiScriptScalarDeclaration.NamedDeclaration::localId).toList());
        assertThrows(UnsupportedOperationException.class, declarations::clear);
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decodeSet(Map.of(
                "nativeScalar", descriptor(2), "nativeScalars", List.of(fade))));
        for (var entries : List.of(List.of(), List.of(fade, fade),
                List.of(fade, Map.of("id", "different", "declaration", descriptor(3))),
                List.of(fade, Map.of("id", "fade", "declaration", width.get("declaration"))),
                List.of(Map.of("id", " ", "declaration", descriptor(2))),
                List.of(Map.of("id", "a".repeat(129), "declaration", descriptor(2))),
                List.of(Map.of("id", "fade", "declaration", descriptor(2), "source", 1)),
                List.of(fade, fade, fade, fade))) {
            assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decodeSet(Map.of("nativeScalars", entries)));
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decodeMetadata(metadata));
        assertEquals(UiScriptScalarDeclaration.decode(descriptor(2)),
                UiScriptScalarDeclaration.decodeMetadata(Map.of("nativeScalar", descriptor(2))));
        assertThrows(IllegalArgumentException.class, () -> new UiScriptObjectConverter().convert(Map.of("type", "panel",
                "children", List.of(Map.of("type", "shape", "props", Map.of("runtimeOpacity", 1, "intrinsicWidth", 2),
                        "meta", metadata)))));
    }

    @Test void detachedConversionRetainsCompiledProgramsForOwnerAdmission() {
        var fade = Map.of("id", "fade", "declaration", descriptor(2));
        var width = Map.of("id", "size", "declaration", Map.of("destination", "intrinsicWidth", "inputs", List.of(),
                "instructions", List.of(List.of(CONSTANT, -1, -1, -1, 24, "px"))));
        var raw = Map.<String, Object>of("nativeScalars", List.of(fade, width), "label", "example");
        var authored = Map.of("type", "shape", "key", A, "props", Map.of("runtimeOpacity", 1, "intrinsicWidth", 2),
                "meta", raw);
        var converter = new UiScriptObjectConverter();
        var spec = converter.convert(authored);
        var compiled = UiScriptScalarDeclaration.decodeSet(spec.metadata());
        assertSame(compiled, UiScriptScalarDeclaration.decodeSet(spec.metadata()));
        assertEquals(UiScriptScalarDeclaration.decodeSet(raw), compiled);
        assertEquals("example", spec.metadata().get("label"));
        assertEquals(1f, spec.props().get("runtimeOpacity"));
        assertEquals(2f, spec.props().get("intrinsicWidth"));
        assertEquals(List.of(fade, width), raw.get("nativeScalars"));
        assertThrows(UnsupportedOperationException.class, compiled::clear);
        assertEquals(compiled, UiScriptScalarDeclaration.decodeSet(converter.convert(authored).metadata()));
        assertThrows(IllegalArgumentException.class, () -> UiScriptScalarDeclaration.decodeSet(Map.of(
                "nativeScalar", spec.metadata().get("nativeScalars"))));

        var singleton = converter.convert(Map.of("type", "shape", "key", A, "props", Map.of("runtimeOpacity", 1),
                "meta", Map.of("nativeScalar", descriptor(2))));
        var single = UiScriptScalarDeclaration.decodeMetadata(singleton.metadata());
        assertSame(single, UiScriptScalarDeclaration.decodeMetadata(singleton.metadata()));
        assertSame(single, UiScriptScalarDeclaration.decodeSet(singleton.metadata()).getFirst().descriptor());
        assertEquals(UiScriptScalarDeclaration.decode(descriptor(2)), single);
    }

    @Test void admissionReusesRetainedWriterAndRejectsChangedProgram() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(UiNodeType.SHAPE));
                var component = runtime.root().componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var writer = mounted.bindDetachedScalar(runtime, UiScriptScalarDeclaration.decode(descriptor(2)));
                for (int i = 0; i < 300; i++) {
                    assertSame(writer, mounted.bindDetachedScalar(runtime, UiScriptScalarDeclaration.decode(descriptor(2))));
                    assertThrows(IllegalArgumentException.class, () -> mounted.bindDetachedScalar(runtime,
                            UiScriptScalarDeclaration.decode(descriptor(3))));
                }
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(component.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                runtime.setTree(root(UiNodeType.IMAGE));
                assertSame(writer, mounted.bindDetachedScalar(runtime, UiScriptScalarDeclaration.decode(descriptor(2))));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                runtime.setTree(null);
                assertFalse(writer.isActive());
                assertThrows(IllegalStateException.class, () -> mounted.bindDetachedScalar(runtime,
                        UiScriptScalarDeclaration.decode(descriptor(2))));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void invalidInputAndForeignRuntimeDoNotPoisonAdmission() {
        try (var services = sources()) {
            var runtime = new UiRuntime(); var foreign = new UiRuntime();
            try {
                runtime.setTree(root(UiNodeType.SHAPE));
                foreign.setTree(root(UiNodeType.SHAPE));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var valid = UiScriptScalarDeclaration.decode(descriptor(2));
                var wrong = UiScriptScalarDeclaration.decode(Map.of("destination", "runtimeOpacity",
                        "inputs", List.of(List.of(1, "scalar")),
                        "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"))));
                assertThrows(IllegalArgumentException.class, () -> mounted.bindDetachedScalar(runtime, wrong));
                assertThrows(IllegalArgumentException.class, () -> mounted.bindDetachedScalar(foreign, valid));
                assertTrue(mounted.bindDetachedScalar(runtime, valid).isActive());
            } finally { foreign.releaseDocument(); runtime.releaseDocument(); }
        }
    }
}
