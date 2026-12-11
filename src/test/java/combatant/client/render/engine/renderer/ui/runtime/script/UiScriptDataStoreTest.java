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
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptDataStoreTest {
    private static UiScriptDataStore.Field field(String name, UiScriptDataStore.Kind kind) {
        return new UiScriptDataStore.Field(name, kind);
    }

    private static UiScriptDataStore store(UiScriptDataStore.Field... fields) {
        return new UiScriptDataStore(new UiScriptDataStore.Schema(fields));
    }

    private static byte[] encode(Map<String, Object> values) {
        var ctx = new UiScriptRenderContext(3, 0.125, 0.01, 320, 240, UiProps.fromDetachedSnapshot(values));
        var packet = new UiScriptPacket();
        packet.prepare(ctx, 1, 2, 0, 3);
        try (var arena = Arena.ofConfined()) {
            var bytes = arena.allocate(packet.size()).asByteBuffer();
            packet.write(bytes);
            byte[] result = new byte[packet.size()];
            bytes.get(0, result);
            return result;
        } finally { packet.clear(); }
    }

    @Test
    void transactionsCopyOnlyChangedPagesAndRetainDetachedRevisions() {
        var fields = new UiScriptDataStore.Field[100];
        for (int i = 0; i < fields.length; i++) fields[i] = field("f" + i, INT);
        var store = store(fields);
        var empty = store.snapshot();
        assertEquals(0, empty.revision());
        assertTrue(empty.isEmpty());
        try (var update = store.begin(0)) {
            for (int i = 0; i < fields.length; i++) update.setInt(i, 1000 + i);
            assertSame(empty, store.snapshot());
            assertThrows(IllegalStateException.class, () -> store.begin(0));
            update.commit();
        }
        var first = store.snapshot();
        assertEquals(100, first.changedCount());
        assertEquals(1, first.revision());
        assertEquals(70, first.schema().fieldId("f70"));
        assertEquals(-1, first.schema().fieldId("unknown"));
        assertEquals(1070, first.getInt(70));
        try (var update = store.begin(1)) {
            update.setInt(70, 9999);
            update.commit();
        }
        var second = store.snapshot();
        assertEquals(3, second.sharedPages(first));
        assertEquals(1, second.changedCount());
        assertEquals(70, second.changedFieldAt(0));
        assertEquals(2, second.fieldRevision(70));
        assertEquals(1, second.fieldRevision(71));
        assertEquals(1070, first.getInt(70));
        assertEquals(9999, second.getInt(70));
        assertSame(second, UiScriptSnapshot.capture(second));
        try (var update = store.begin(2)) {
            update.setInt(70, 9999);
            assertSame(second, update.commit());
        }
        try (var update = store.begin(2)) {
            update.setInt(70, 0);
            update.setInt(70, 9999);
            assertSame(second, update.commit());
        }
        try (var update = store.begin(2)) {
            update.remove(70);
        }
        assertSame(second, store.snapshot());
        assertThrows(IllegalStateException.class, () -> store.begin(1));
        try (var update = store.begin(2)) {
            assertThrows(IllegalArgumentException.class, () -> update.setLong(70, 3));
            update.remove(70);
            update.commit();
        }
        assertEquals(3, store.snapshot().fieldRevision(70));
        assertFalse(store.snapshot().isPresent(70));
        assertTrue(second.isPresent(70));
        assertThrows(IllegalStateException.class, () -> store.snapshot().getInt(70));
        assertThrows(IllegalArgumentException.class, () -> store(field("x", INT), field("x", LONG)));
    }

    @Test
    void typedSlotsMatchExistingWireBytesForEveryPrimitiveWidthAndPresence() {
        var store = store(field("bool", BOOLEAN), field("byte", BYTE), field("short", SHORT), field("char", CHAR),
                field("int", INT), field("long", LONG), field("float", FLOAT), field("double", DOUBLE),
                field("null", INT), field("undefined", VALUE), field("missing", LONG), field("big", VALUE),
                field("array", VALUE), field("dynamic", VALUE));
        var initial = store.snapshot();
        assertTrue(Arrays.equals(encode(Map.of()), encode(initial)));
        var floats = new float[]{-0.0f, Float.intBitsToFloat(0x7fc00042)};
        var expected = new LinkedHashMap<String, Object>();
        expected.put("bool", true); expected.put("byte", (byte) -128); expected.put("short", (short) -12345);
        expected.put("char", '\ud800'); expected.put("int", Integer.MIN_VALUE);
        expected.put("long", 9007199254740993L); expected.put("float", -0.0f);
        expected.put("double", Double.longBitsToDouble(0x7ff8000000000032L));
        expected.put("null", null); expected.put("undefined", Undefined.VALUE);
        expected.put("big", new BigInteger("18446744073709551615"));
        expected.put("array", UiScriptSnapshot.capture(Map.of("a", floats)).get("a"));
        expected.put("dynamic", (short) 1000);
        try (var update = store.begin(0)) {
            update.setValue(13, (short) 1000);
            update.setDouble(7, (Double) expected.get("double"));
            update.setFloat(6, -0.0f); update.setBoolean(0, true); update.setByte(1, (byte) -128);
            update.setShort(2, (short) -12345); update.setChar(3, '\ud800'); update.setInt(4, Integer.MIN_VALUE);
            update.setLong(5, 9007199254740993L); update.setNull(8); update.setUndefined(9);
            update.setValue(11, expected.get("big")); update.setValue(12, floats);
            floats[0] = 8;
            update.commit();
        }
        var result = store.snapshot();
        assertEquals(expected, result);
        assertEquals(expected.keySet().stream().toList(), new ArrayList<>(result.keySet()));
        assertEquals((byte) -128, result.getByte(1));
        assertEquals((short) -12345, result.getShort(2));
        assertEquals((long) '\ud800', result.getChar(3));
        assertEquals(9007199254740993L, result.getLong(5));
        assertEquals(0x80000000L, Float.floatToRawIntBits(result.getFloat(6)) & 0xffffffffL);
        assertEquals(0x7ff8000000000032L, Double.doubleToRawLongBits(result.getDouble(7)));
        assertTrue(result.isNull(8)); assertTrue(result.isUndefined(9)); assertFalse(result.isPresent(10));
        byte[] wire = encode(result);
        assertEquals(wire.length, result.packetBytes());
        assertTrue(Arrays.equals(encode(expected), wire));
        try (var update = store.begin(1)) {
            update.setDouble(7, Double.longBitsToDouble(0x7ff8000000000033L));
            update.commit();
        }
        assertEquals(2, store.snapshot().fieldRevision(7));
        assertEquals(0x7ff8000000000033L, Double.doubleToRawLongBits(store.snapshot().getDouble(7)));
        assertFalse(Arrays.equals(wire, encode(store.snapshot())));
    }

    private static boolean same(String kind, List<String> path, Map<String, ?> a, Map<String, ?> b) {
        var deps = List.of(new UiScriptDependencies.Dependency(kind, path));
        return UiScriptDependencies.equivalent(deps, new UiScriptDependencies.Inputs(1, 0, 0, 100, 100, a),
                new UiScriptDependencies.Inputs(2, 0, 0, 100, 100, b));
    }

    @Test
    void unchangedFieldStampsSkipOnlyTheCorrectSourceAndDependencyScope() {
        var store = store(field("score", LONG), field("data", VALUE), field("other", INT));
        try (var update = store.begin(0)) {
            update.setLong(0, 9007199254740993L); update.setValue(1, new int[]{1000, 2000});
            update.setInt(2, 1); update.commit();
        }
        var a = store.snapshot();
        try (var update = store.begin(1)) { update.setInt(2, 2); update.commit(); }
        var b = store.snapshot();
        assertTrue(same("value", List.of("props", "data", "0"), a, b));
        assertTrue(same("value", List.of("props", "score"), a, b));
        assertTrue(same("keys", List.of("props"), a, b));
        assertFalse(same("value", List.of("props"), a, b));
        assertFalse(same("value", List.of("props", "other"), a, b));
        assertFalse(same("value", List.of("frame"), a, b));
        assertSame(a.get("data"), b.get("data"));
        try (var update = store.begin(2)) { update.remove(0); update.setValue(1, new int[]{1000, 2000}); update.commit(); }
        var c = store.snapshot();
        assertTrue(same("value", List.of("props", "data", "1"), b, c));
        assertFalse(same("has", List.of("props", "score"), b, c));
        assertFalse(same("keys", List.of("props"), b, c));
        var independent = new UiScriptDataStore(a.schema());
        try (var update = independent.begin(0)) { update.setLong(0, 9007199254740992L); update.commit(); }
        assertFalse(same("value", List.of("props", "score"), a, independent.snapshot()));
        assertTrue(same("value", List.of("props", "unknown"), a, b));
        // A legacy map is compared by actual value, not by a revision stamp.
        assertFalse(same("value", List.of("props", "score"), a, Map.of("score", 9007199254740992L)));
        assertTrue(same("value", List.of("props", "score"), a, Map.of("score", 9007199254740993L)));
    }

    @Test
    void aggregateValueAndByteLimitsRejectBeforePublication() {
        var store = store(field("a", VALUE), field("b", VALUE));
        try (var update = store.begin(0)) { update.setValue(0, "initial"); update.commit(); }
        var first = store.snapshot();
        try (var update = store.begin(1)) {
            update.setValue(0, new int[MAX_VALUES / 2]); update.setValue(1, new int[MAX_VALUES / 2]);
            assertThrows(IllegalArgumentException.class, update::commit);
        }
        assertSame(first, store.snapshot());
        String large = "x".repeat(MAX_BYTES / 4);
        try (var update = store.begin(1)) {
            update.setValue(0, large); update.setValue(1, large);
            assertThrows(IllegalArgumentException.class, update::commit);
        }
        assertSame(first, store.snapshot());
        try (var update = store.begin(1)) {
            assertThrows(IllegalArgumentException.class, () -> update.setValue(0, BigInteger.ONE.shiftLeft(MAX_BIGINT_BITS)));
            var cycle = new Object[1]; cycle[0] = cycle;
            assertThrows(IllegalArgumentException.class, () -> update.setValue(0, cycle));
            Object deep = List.of(1);
            for (int i = 0; i < MAX_DEPTH; i++) deep = List.of(deep);
            final Object invalidDepth = deep;
            assertThrows(IllegalArgumentException.class, () -> update.setValue(0, invalidDepth));
            update.setValue(1, new int[]{1, 2}); update.commit();
        }
        assertEquals("initial", store.snapshot().get("a"));
        assertEquals(2, store.snapshot().revision());
        assertEquals(5, store.snapshot().logicalValues());
        assertTrue(Arrays.equals(encode(new LinkedHashMap<>(store.snapshot())), encode(store.snapshot())));

        var bounded = store(field("a", VALUE), field("b", VALUE), field("c", VALUE));
        try (var update = bounded.begin(0)) {
            int[] nearLimit = new int[MAX_VALUES - 2];
            update.setValue(0, nearLimit); update.setValue(1, nearLimit);
            assertThrows(IllegalArgumentException.class, () -> update.setValue(2, nearLimit));
            update.remove(0); update.commit();
        }
        assertEquals(MAX_VALUES, bounded.snapshot().logicalValues());
        assertTrue(bounded.snapshot().isPresent(1));
        assertFalse(bounded.snapshot().isPresent(2));
    }

    @Test
    void mutableNestedInputsAreDetachedAndEnumerationOrderIsObserved() {
        var store = store(field("data", VALUE));
        var source = new LinkedHashMap<String, Object>();
        var array = new int[]{1000, 2000};
        source.put("a", array); source.put("b", 3);
        try (var update = store.begin(0)) { update.setValue(0, source); array[0] = 7; source.clear(); update.commit(); }
        var first = store.snapshot();
        var detached = (Map<?, ?>) first.get("data");
        assertEquals(List.of(1000, 2000), detached.get("a"));
        assertEquals(List.of("a", "b"), new ArrayList<>(detached.keySet()));
        assertThrows(UnsupportedOperationException.class, () -> first.put("a", 5));
        assertThrows(UnsupportedOperationException.class, () -> first.entrySet().iterator().next().setValue(5));
        assertThrows(UnsupportedOperationException.class, detached::clear);
        source.put("b", 3); source.put("a", new int[]{1000, 2000});
        try (var update = store.begin(1)) { update.setValue(0, source); update.commit(); }
        assertFalse(same("keys", List.of("props", "data"), first, store.snapshot()));
        assertTrue(same("value", List.of("props", "data", "a", "0"), first, store.snapshot()));
        assertTrue(Arrays.equals(encode(new LinkedHashMap<>(store.snapshot())), encode(store.snapshot())));
    }

    @Test
    void snapshotsCrossThreadsButProducerTransactionsDoNot() throws InterruptedException {
        var store = store(field("x", INT));
        try (var update = store.begin(0)) { update.setInt(0, 1000); update.commit(); }
        var old = store.snapshot();
        try (var update = store.begin(1)) { update.setInt(0, 2000); update.commit(); }
        var failure = new AtomicReference<Throwable>();
        Thread reader = new Thread(() -> {
            try {
                assertEquals(1000, old.getInt(0));
                assertEquals(2000, store.snapshot().getInt(0));
                assertSame(old, UiScriptSnapshot.capture(old));
                assertTrue(Arrays.equals(encode(Map.of("x", 1000)), encode(old)));
                assertThrows(IllegalStateException.class, () -> store.begin(2));
            } catch (Throwable t) { failure.set(t); }
        });
        reader.start(); reader.join();
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    @Test
    void cachedPacketSizeAndFieldStampsMatchOrdinaryEncodingAcrossRevisions() {
        var fields = new UiScriptDataStore.Field[67];
        for (int i = 0; i < fields.length; i++) fields[i] = field("field" + i, VALUE);
        var store = store(fields);
        var random = new Random(0x5a17);
        for (int iteration = 0; iteration < 100; iteration++) {
            var before = store.snapshot();
            try (var update = store.begin(before.revision())) {
                for (int i = 0; i < 7; i++) {
                    int slot = random.nextInt(fields.length);
                    switch (random.nextInt(8)) {
                        case 0 -> update.remove(slot);
                        case 1 -> update.setNull(slot);
                        case 2 -> update.setUndefined(slot);
                        case 3 -> update.setValue(slot, random.nextLong());
                        case 4 -> update.setValue(slot, "\ud800" + random.nextInt(100));
                        case 5 -> update.setValue(slot, new short[]{(short) random.nextInt(), 8});
                        case 6 -> update.setValue(slot, List.of(1, "two", true));
                        default -> update.setValue(slot, Float.intBitsToFloat(random.nextInt()));
                    }
                }
                update.commit();
            }
            var result = store.snapshot();
            byte[] ordinary = encode(new LinkedHashMap<>(result));
            assertTrue(Arrays.equals(ordinary, encode(result)));
            assertEquals(ordinary.length, result.packetBytes());
            if (before == result) continue;
            for (int i = 0; i < result.changedCount(); i++) {
                assertEquals(result.revision(), result.fieldRevision(result.changedFieldAt(i)));
            }
        }
    }
}
