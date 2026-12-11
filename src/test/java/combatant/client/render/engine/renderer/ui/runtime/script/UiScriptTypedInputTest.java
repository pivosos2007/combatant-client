/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.reflect.Array;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptTypedInputTest {
    private static Map<String, Object> arrays() {
        var source = new LinkedHashMap<String, Object>();
        source.put("bytes", new byte[]{-128, 127});
        source.put("shorts", new short[]{-30000, 30000});
        source.put("ints", new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE});
        source.put("longs", new long[]{Long.MIN_VALUE, 9007199254740993L, Long.MAX_VALUE});
        source.put("floats", new float[]{-0.0f, Float.intBitsToFloat(0x7fc00032), Float.POSITIVE_INFINITY});
        source.put("doubles", new double[]{-0.0, Double.longBitsToDouble(0x7ff8000000000032L), Double.NEGATIVE_INFINITY});
        source.put("bools", new boolean[]{true, false, true});
        source.put("chars", new char[]{'\u0416', '\ud800', '\u0000', '\uffff'});
        source.put("empty", new long[0]);
        return source;
    }

    private static Map<String, Object> boxed(Map<String, Object> source) {
        var result = new LinkedHashMap<String, Object>();
        for (var entry : source.entrySet()) {
            Object array = entry.getValue();
            var list = new ArrayList<Object>(Array.getLength(array));
            for (int i = 0; i < Array.getLength(array); i++) list.add(Array.get(array, i));
            result.put(entry.getKey(), list);
        }
        return result;
    }

    private static byte[] encode(Map<String, Object> snapshot) {
        var context = new UiScriptRenderContext(7, 1.25, 0.125, 320, 240,
                UiProps.fromDetachedSnapshot(snapshot));
        var packet = new UiScriptPacket();
        packet.prepare(context, 1, 2, 0, 3);
        try (var arena = Arena.ofConfined()) {
            var buffer = arena.allocate(packet.size()).asByteBuffer();
            packet.write(buffer);
            byte[] result = new byte[packet.size()];
            buffer.get(0, result);
            return result;
        } finally {
            packet.clear();
        }
    }

    @Test
    void snapshotsAllPrimitiveWidthsWithoutExposingMutableArrays() {
        var source = arrays();
        var expected = boxed(source);
        var detached = UiScriptSnapshot.capture(source);
        assertEquals(expected, detached);
        for (String key : source.keySet()) {
            var view = (UiScriptValueVector.ListView) detached.get(key);
            assertTrue(view.isPackedArray());
            assertEquals(expected.get(key).hashCode(), view.hashCode());
            assertThrows(UnsupportedOperationException.class, () -> view.add(1));
            if (!view.isEmpty()) assertEquals(((List<?>) expected.get(key)).getFirst().getClass(), view.getFirst().getClass());
        }
        ((int[]) source.get("ints"))[0] = 100;
        ((char[]) source.get("chars"))[1] = 'x';
        ((long[]) source.get("longs"))[0] = 123;
        assertEquals(expected, detached);
        var repeated = UiScriptSnapshot.capture(detached);
        for (String key : detached.keySet()) assertSame(detached.get(key), repeated.get(key));
        var nested = UiScriptSnapshot.capture(Map.of("nested", new Object[]{new int[]{1024}, new char[]{'\u0416'}}));
        var values = (List<?>) nested.get("nested");
        assertTrue(((UiScriptValueVector.ListView) values.getFirst()).isPackedArray());
        assertEquals(List.of(List.of(1024), List.of('\u0416')), values);
    }

    @Test
    void primitiveArrayPacketsMatchOriginalBoxedEncoding() {
        var source = arrays();
        var packed = new LinkedHashMap<String, Object>(UiScriptSnapshot.capture(source));
        var ordinary = boxed(source);
        packed.put("nullable", null); ordinary.put("nullable", null);
        packed.put("undefined", Undefined.VALUE); ordinary.put("undefined", Undefined.VALUE);
        packed.put("big", new BigInteger("18446744073709551615")); ordinary.put("big", packed.get("big"));
        assertTrue(Arrays.equals(encode(ordinary), encode(packed)));
        assertTrue(Arrays.equals(encode(ordinary), encode(UiScriptSnapshot.capture(packed))));
    }

    @Test
    void nestedTypedResultProjectionsPreserveJavaProjectionWireSemantics() {
        var values = new UiScriptValueVector.Builder(5);
        values.primitive(I8, -20); // result projections normalize narrow integers to Integer
        values.primitive(I16, 30000);
        values.primitive(UNDEFINED, 0); // result projections normalize undefined to null
        values.primitive(F64, 0x7ff8000000000032L);
        values.object("\ud800");
        var list = values.finish().list();
        var fields = new UiScriptValueVector.Builder(3);
        fields.object(list);
        fields.primitive(I64, Long.MIN_VALUE);
        fields.primitive(F32, Float.floatToRawIntBits(-0.0f));
        var record = new UiScriptValueVector.Record(new String[]{"list", "long", "zero"}, fields.finish());
        var ordinary = new LinkedHashMap<String, Object>();
        ordinary.put("list", new ArrayList<>(list));
        ordinary.put("long", Long.MIN_VALUE);
        ordinary.put("zero", -0.0f);
        assertTrue(Arrays.equals(encode(Map.of("data", ordinary)), encode(Map.of("data", record))));
    }

    @Test
    void packedArraysRespectSnapshotAndPacketLimits() {
        Object empty = new int[0], nonempty = new int[]{1};
        for (int i = 0; i < MAX_DEPTH - 1; i++) {
            empty = List.of(empty);
            nonempty = List.of(nonempty);
        }
        encode(UiScriptSnapshot.capture(Map.of("data", empty)));
        final Object tooDeep = nonempty;
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(Map.of("data", tooDeep)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(Map.of("data", new int[MAX_VALUES])));
        var reusable = UiScriptSnapshot.capture(Map.of("data", new int[MAX_VALUES / 2])).get("data");
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(Map.of("data", List.of(reusable, reusable))));
        assertThrows(IllegalArgumentException.class, () -> encode(Map.of("data", List.of(reusable, reusable))));
        var cyclic = new Object[1]; cyclic[0] = cyclic;
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(Map.of("data", cyclic)));
    }

    @Test
    void packedArraysParticipateInUnboxedDependenciesWithExactElementTypes() {
        var left = UiScriptSnapshot.capture(Map.of("data", new long[]{9007199254740993L, Long.MIN_VALUE}));
        var right = UiScriptSnapshot.capture(Map.of("data", new long[]{9007199254740993L, Long.MIN_VALUE}));
        var a = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, left);
        var b = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, right);
        var dep = List.of(new UiScriptDependencies.Dependency("value", List.of("props", "data", "0")));
        assertTrue(UiScriptDependencies.equivalent(dep, a, b));
        var changed = new UiScriptDependencies.Inputs(0, 0, 0, 0, 0,
                UiScriptSnapshot.capture(Map.of("data", new long[]{9007199254740992L, Long.MIN_VALUE})));
        assertFalse(UiScriptDependencies.equivalent(dep, a, changed));
        var packedByte = (List<?>) UiScriptSnapshot.capture(Map.of("x", new byte[]{1})).get("x");
        var result = new UiScriptValueVector.Builder(1); result.primitive(I8, 1);
        assertFalse(packedByte.equals(result.finish().list()));
        assertEquals(List.of((byte) 1), packedByte);
        var packedChar = UiScriptSnapshot.capture(Map.of("data", new char[]{'\u0416'}));
        var boxedChar = Map.of("data", List.of('\u0416'));
        assertTrue(UiScriptDependencies.equivalent(dep,
                new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, packedChar),
                new UiScriptDependencies.Inputs(0, 0, 0, 0, 0, boxedChar)));
    }
}
