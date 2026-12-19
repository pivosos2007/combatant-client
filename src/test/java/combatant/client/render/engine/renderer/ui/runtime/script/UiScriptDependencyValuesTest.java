/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.AbstractCollection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptDependencyValuesTest {
    private static UiScriptDependencies.Inputs inputs(Object data) {
        return new UiScriptDependencies.Inputs(7, 0.25, 0.125, 320, 240, Map.of("data", data));
    }

    private static boolean same(String kind, Object left, Object right, String... tail) {
        var path = new ArrayList<>(List.of("props", "data"));
        path.addAll(List.of(tail));
        return UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency(kind, path)), inputs(left), inputs(right));
    }

    @Test
    void surfaceDependenciesAreContextReadsNotPropsSubscriptions() {
        var props = Map.of("surfaceMaterials", "user field");
        var a = new UiScriptDependencies.Inputs(7, 0, 0, 100, 100, props,
                Map.of("revision", 9007199254740993L, "entries", List.of()));
        var b = new UiScriptDependencies.Inputs(7, 0, 0, 100, 100, props,
                Map.of("revision", 9007199254740994L, "entries", List.of()));
        var ordinary = new UiScriptDependencies.Inputs(7, 0, 0, 100, 100, props);
        assertFalse(UiScriptDependencies.samePayload(a, b));
        assertFalse(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency(
                "value", List.of("surfaceMaterials", "revision"))), a, b));
        assertTrue(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency(
                "value", List.of("props", "surfaceMaterials"))), a, b));
        assertFalse(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency(
                "has", List.of("surfaceMaterials"))), a, ordinary));
        assertFalse(UiScriptDependencies.equivalent(null, a, b));
    }

    @Test
    void primitiveArraysAndTypedVectorsCompareWithoutChangingJsNumericSemantics() {
        int[] values = new int[10_000];
        var builder = new UiScriptValueVector.Builder(values.length);
        for (int i = 0; i < values.length; i++) {
            values[i] = i - 5000;
            builder.primitive(I32, values[i]);
        }
        var typed = builder.finish().list();
        assertTrue(same("value", typed, values));
        assertTrue(same("value", values, typed));
        assertTrue(same("value", values, values.clone()));
        assertTrue(same("value", typed, values, "9000"));
        assertTrue(same("value", typed, values, "length"));
        values[9000]++;
        assertFalse(same("value", typed, values));
        assertFalse(same("value", values, typed, "9000"));
        assertTrue(same("value", typed, values, "8999"));
        assertTrue(same("has", typed, new int[0], "0001"));
        assertTrue(same("has", typed, new int[0], "2147483648"));
        assertTrue(same("has", typed, new int[0], "9999999999"));
        assertFalse(same("has", typed, new int[0], "0"));
    }

    @Test
    void preservesWideIntegerSignedZeroNaNAndPresence() {
        var builder = new UiScriptValueVector.Builder(5);
        builder.primitive(I64, Long.MIN_VALUE);
        builder.primitive(F32, Float.floatToRawIntBits(-0.0f));
        builder.primitive(F64, 0x7ff8000000000032L);
        builder.primitive(I16, -1000);
        builder.primitive(NULL, 0);
        var record = new UiScriptValueVector.Record(new String[]{"wide", "zero", "nan", "small", "nil"}, builder.finish());
        var ordinary = new LinkedHashMap<String,Object>();
        ordinary.put("wide", BigInteger.valueOf(Long.MIN_VALUE));
        ordinary.put("zero", -0.0d);
        ordinary.put("nan", Double.NaN);
        ordinary.put("small", -1000L);
        ordinary.put("nil", null);
        assertTrue(same("value", record, ordinary));
        assertTrue(same("value", ordinary, record));
        assertTrue(same("value", record, ordinary, "wide"));
        assertTrue(same("value", record, ordinary, "zero"));
        assertTrue(same("value", record, ordinary, "small"));
        ordinary.put("wide", new BigInteger("9223372036854775808"));
        assertFalse(same("value", record, ordinary, "wide"));
        ordinary.put("wide", (double) Long.MIN_VALUE);
        assertFalse(same("value", record, ordinary, "wide"));
        ordinary.put("zero", 0.0d);
        assertFalse(same("value", record, ordinary, "zero"));
        assertTrue(same("has", record, ordinary, "nil"));
        ordinary.remove("nil");
        assertFalse(same("has", record, ordinary, "nil"));
        assertFalse(same("value", record, ordinary, "nil"));
        assertTrue(same("has", record, ordinary, "nil", "length"));
    }

    @Test
    void evaluatesWholeInputAndKeyOrderWithoutCopyingCollections() {
        var first = new LinkedHashMap<String,Object>(); first.put("one", 1); first.put("two", 2);
        var reordered = new LinkedHashMap<String,Object>(); reordered.put("two", 2); reordered.put("one", 1);
        assertFalse(same("keys", first, reordered));
        assertFalse(same("value", first, reordered));
        reordered.clear(); reordered.put("one", 100); reordered.put("two", 2);
        assertTrue(same("keys", first, reordered));
        assertFalse(same("value", first, reordered));
        var sequence = new AbstractCollection<Integer>() {
            @Override public int size() { return 3; }
            @Override public Iterator<Integer> iterator() { return List.of(1000, 2000, 3000).iterator(); }
            @Override public Object[] toArray() { throw new AssertionError("must not copy collection"); }
        };
        assertTrue(UiScriptDependencies.samePayload(inputs(sequence), inputs(new int[]{1000, 2000, 3000})));
        assertTrue(UiScriptDependencies.equivalent(null, inputs(new long[]{Long.MIN_VALUE}), inputs(new long[]{Long.MIN_VALUE})));
        assertFalse(UiScriptDependencies.equivalent(null, inputs(new double[]{-0.0}), inputs(new double[]{0.0})));
        assertTrue(UiScriptDependencies.equivalent(null, inputs(new double[]{Double.NaN}), inputs(new double[]{Double.longBitsToDouble(0x7ff8000000000001L)})));
    }

    @Test
    void readsContextScalarsAndKeepsValidatedDetachedPaths() {
        var path = new UiScriptValueVector.Builder(2);
        path.object("props"); path.object("data");
        var immutable = path.finish().list();
        var parsed = UiScriptDependencies.parse(List.of(List.of("value", immutable)));
        assertSame(immutable, parsed.getFirst().path());
        var mutable = new ArrayList<>(List.of("props", "data"));
        var copied = UiScriptDependencies.parse(List.of(List.of("value", mutable)));
        mutable.clear();
        assertEquals(List.of("props", "data"), copied.getFirst().path());
        assertEquals(null, UiScriptDependencies.parse(List.of(List.of("value", Arrays.asList("props", null)))));
        var a = new UiScriptDependencies.Inputs(Long.MAX_VALUE, -0.0, Double.NaN, 320, 240, Map.of());
        var b = new UiScriptDependencies.Inputs(Long.MAX_VALUE - 1, 0.0, Double.NaN, 320, 240, Map.of());
        assertFalse(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency("value", List.of("frame"))), a, b));
        assertFalse(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency("value", List.of("time"))), a, b));
        assertTrue(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency("value", List.of("delta"))), a, b));
        assertTrue(UiScriptDependencies.equivalent(List.of(new UiScriptDependencies.Dependency("value", List.of("width"))), a, b));
    }
}
