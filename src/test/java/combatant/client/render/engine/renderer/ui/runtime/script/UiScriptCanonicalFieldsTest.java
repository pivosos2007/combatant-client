/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptCanonicalFieldsTest {
    private static ByteBuffer packet(long base, long revision) {
        var b = ByteBuffer.allocateDirect(4096).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) VERSION).putShort((short) RESULT_SCHEMA);
        b.putInt(0).putInt(1).putLong(1).putLong(2).putLong(base).putLong(revision);
        b.putInt(HEADER_BYTES).putInt(0).putLong(0);
        return b;
    }

    private static void string(ByteBuffer b, String value) {
        b.putInt(value.length());
        for (int i = 0; i < value.length(); i++) b.putChar(value.charAt(i));
    }

    private static void text(ByteBuffer b, String value) {
        b.put((byte) STRING);
        string(b, value);
    }

    private static void define(ByteBuffer b, int template, int handle, String... fields) {
        b.put((byte) DEFINE_NODE).putInt(template).putInt(handle).putInt(fields.length);
        for (String field : fields) {
            b.put((byte) 0);
            string(b, field);
        }
    }

    private static UiScriptRenderResult read(UiScriptResultPacket reader, Templates state, ByteBuffer b, long revision) {
        int size = b.position();
        b.putInt(8, size).putInt(52, size - HEADER_BYTES).position(0);
        return reader.read(b, 1, 2, state.revision(), revision, state, false);
    }

    private static void firstValue(ByteBuffer b) {
        b.put((byte) ARRAY).putInt(2).put((byte) BIGINT);
        string(b, "18446744073709551615");
        b.put((byte) F64).putDouble(-0.0);
    }

    private static void secondValue(ByteBuffer b) {
        b.put((byte) RECORD).putInt(1);
        string(b, "value"); b.put((byte) I32).putInt(99);
    }

    @Test
    void reorderedTemplateReusesExactNamedPayloadsButKeepsAuthoredOrder() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1);
            // Java's equal String hash codes must not alias canonical names.
            define(first, 1, 1, "type", "key", "Aa", "BB", "nullable", "undefined");
            text(first, "panel"); text(first, "root"); firstValue(first); secondValue(first);
            first.put((byte) NULL).put((byte) UNDEFINED);
            var old = read(reader, state, first, 1).root();
            var reordered = packet(1, 2);
            define(reordered, 2, 1, "BB", "nullable", "key", "undefined", "Aa", "type");
            secondValue(reordered); reordered.put((byte) NULL); text(reordered, "root");
            reordered.put((byte) UNDEFINED); firstValue(reordered); text(reordered, "panel");
            var next = read(reader, state, reordered, 2).root();
            assertNotSame(old, next);
            assertSame(old.props().get("Aa"), next.props().get("Aa"));
            assertSame(old.props().get("BB"), next.props().get("BB"));
            assertEquals(List.of("BB", "nullable", "undefined", "Aa"), new ArrayList<>(next.props().values().keySet()));
            assertTrue(next.props().containsKey("nullable"));
            assertTrue(next.props().containsKey("undefined"));
            assertFalse(next.props().containsKey("missing"));
            var array = (List<?>) next.props().get("Aa");
            assertEquals(new BigInteger("18446744073709551615"), array.getFirst());
            assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits((double) array.getLast()));
            assertEquals(6, state.reusedValues());
            assertEquals(0, state.decodedValues());
            assertEquals(0, state.copiedValuePayloadBytes());

            var invalid = packet(2, 3);
            define(invalid, 3, 1, "newField", "type");
            text(invalid, "not committed"); invalid.put((byte) REUSE_SLOT);
            assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, invalid, 3));
            assertEquals(2, state.revision());
            assertEquals(2, state.size());

            var same = packet(2, 4);
            same.put((byte) INSTANTIATE_NODE).putInt(2).putInt(1);
            for (int i = 0; i < 6; i++) same.put((byte) REUSE_SLOT);
            assertSame(next, read(reader, state, same, 4).root());

            var reset = packet(0, 5);
            define(reset, 1, 1, "type", "key", "BB", "Aa");
            text(reset, "panel"); text(reset, "root"); secondValue(reset); firstValue(reset);
            var fresh = read(reader, state, reset, 5).root();
            assertEquals(Map.of("value", 99), fresh.props().get("BB"));
            assertEquals(0, state.reusedValues());
            assertEquals(1, state.size());
            assertEquals(array, fresh.props().get("Aa"));
        }
    }

    @Test
    void canonicalFieldSlotsAreAvailableToRetainedBranchCarry() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1);
            define(first, 1, 1, "type", "key", "children");
            text(first, "panel"); text(first, "root");
            define(first, 2, 2, "type", "Aa", "key", "BB");
            text(first, "panel"); firstValue(first); text(first, "child"); secondValue(first);
            var original = read(reader, state, first, 1).root().children().getFirst();

            var warm = packet(1, 2);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            warm.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
            warm.put((byte) INSTANTIATE_NODE).putInt(2).putInt(2);
            for (int i = 0; i < 4; i++) warm.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, warm, 2).root().children().getFirst());

            var changed = packet(2, 3);
            define(changed, 3, 1, "children", "type", "key", "tag");
            changed.put((byte) REUSE_SUBTREE).putInt(2);
            text(changed, "panel"); text(changed, "root"); text(changed, "changed");
            var next = read(reader, state, changed, 3).root();
            assertSame(original, next.children().getFirst());
            assertEquals("changed", next.props().get("tag"));
            assertEquals(1, state.carriedNodes());
            assertEquals(1, state.visitedNodes());
        }
    }

    @Test
    void typedFieldFrameUsesTheSamePrecedenceAsMapAuthoring() {
        var converter = new UiScriptObjectConverter();
        var authored = new java.util.LinkedHashMap<String, Object>();
        authored.put("type", "panel");
        authored.put("key", "root");
        authored.put("width", 10);
        authored.put("onClick", "newAction");
        authored.put("class", "b");
        authored.put("className", "a");
        authored.put("style", Map.of("width", 20));
        authored.put("events", Map.of("click", "oldAction"));
        authored.put("meta", Map.of("id", 7));
        authored.put("custom", "value");
        var expected = converter.nodeFields(authored, List.of());
        var fields = new UiScriptNodeFields();
        String[] keys = authored.keySet().toArray(String[]::new);
        fields.begin(new UiScriptNodeFields.Shape(keys, new int[keys.length]));
        for (int i = 0; i < keys.length; i++) fields.set(i, authored.get(keys[i]));
        var actual = converter.nodeFields(fields, List.of());
        fields.clear();
        assertEquals(expected.props().values(), actual.props().values());
        assertEquals(expected.inlineStyle().values(), actual.inlineStyle().values());
        assertEquals(expected.events(), actual.events());
        assertEquals(expected.metadata(), actual.metadata());
        assertEquals("a b", actual.styleClass());
        assertEquals("newAction", actual.events().get("click"));
        assertEquals(20, actual.inlineStyle().values().get("width"));
        assertFalse(actual.props().containsKey("width"));
        assertFalse(actual.props().containsKey("onClick"));
    }

    @Test
    void orderedScratchFramesPreservePresenceAndDoNotEscapeToSpecs() {
        var fields = new UiScriptNodeFields();
        var shape = new UiScriptNodeFields.Shape(
                new String[]{"type", "key", "children", "Aa", "BB", "props"}, new int[]{1, 2, 9, 10, 11, 6});
        var converter = new UiScriptObjectConverter();
        fields.begin(shape);
        fields.set(0, "panel"); fields.set(1, "root"); fields.set(3, "shorthand");
        fields.set(4, null); fields.set(5, Map.of("Aa", "explicit"));
        assertTrue(fields.containsKey("BB"));
        assertFalse(fields.containsKey("missing"));
        assertFalse(fields.containsKey("children"));
        var first = converter.nodeFields(fields, List.of());
        fields.clear();
        fields.begin(new UiScriptNodeFields.Shape(new String[]{"type", "Aa"}, new int[]{1, 10}));
        fields.set(0, "panel"); fields.set(1, "replacement");
        var second = converter.nodeFields(fields, List.of());
        fields.clear();
        assertEquals("explicit", first.props().get("Aa"));
        assertTrue(first.props().containsKey("BB"));
        assertNull(first.props().get("BB"));
        assertEquals(List.of("Aa", "BB"), new ArrayList<>(first.props().values().keySet()));
        assertEquals("replacement", second.props().get("Aa"));
        assertFalse(second.props().containsKey("BB"));
    }
    @Test
    void nativePrimitiveWidthsSurviveReuseAndDetachedLifetime() {
        var reader = new UiScriptResultPacket();
        var state = new Templates();
        var names = new String[]{"type", "key", "i8", "i16", "i32", "i64", "f32", "f64", "nan", "yes", "no", "nil", "undef"};
        try (state) {
            var initial = packet(0, 1);
            define(initial, 1, 1, names);
            text(initial, "panel"); text(initial, "root");
            initial.put((byte) I8).put((byte) -127);
            initial.put((byte) I16).putShort((short) -32001);
            initial.put((byte) I32).putInt(Integer.MIN_VALUE);
            initial.put((byte) I64).putLong(Long.MIN_VALUE + 1);
            initial.put((byte) F32).putInt(0x80000000);
            initial.put((byte) F64).putLong(0x8000000000000000L);
            initial.put((byte) F64).putLong(0x7ff8000000000123L);
            initial.put((byte) TRUE).put((byte) FALSE).put((byte) NULL).put((byte) UNDEFINED);
            var original = read(reader, state, initial, 1).root();
            assertPrimitiveValues(original.props().values());
            assertEquals(11, state.retainedPrimitiveSlots());
            assertEquals(2, state.retainedObjectProjections());
            assertEquals(7, state.numericProjections());

            var warm = packet(1, 2);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < names.length; i++) warm.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, warm, 2).root());
            assertEquals(0, state.numericProjections());
            assertEquals(0, state.decodedValues());
            assertEquals(0, state.copiedValuePayloadBytes());

            var changed = packet(2, 3);
            changed.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < names.length - 1; i++) changed.put((byte) REUSE_SLOT);
            changed.put((byte) NULL); // undefined -> null remains a distinct native change
            var next = read(reader, state, changed, 3).root();
            assertNotSame(original, next);
            assertPrimitiveValues(next.props().values());
            assertEquals(1, state.decodedValues());
            assertEquals(names.length - 1, state.reusedValues());
            assertEquals(1, state.copiedValuePayloadBytes());
            assertEquals(7, state.numericProjections());

            var bad = packet(3, 4);
            bad.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < names.length - 1; i++) bad.put((byte) REUSE_SLOT);
            bad.put((byte) I64).putInt(42); // truncated primitive
            assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, bad, 4));
            assertEquals(3, state.revision());
            assertEquals(7, state.numericProjections());
            assertEquals(11, state.retainedPrimitiveSlots());

            var recover = packet(3, 5);
            recover.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < names.length; i++) recover.put((byte) REUSE_SLOT);
            assertSame(next, read(reader, state, recover, 5).root());
            assertEquals(0, state.numericProjections());
            var reset = packet(0, 6);
            define(reset, 1, 1, "type"); text(reset, "panel");
            read(reader, state, reset, 6);
            assertEquals(0, state.retainedPrimitiveSlots());
            state.close();
            assertEquals(0, state.retainedObjectProjections());
            assertEquals(0, state.projectionCapacity());
            assertPrimitiveValues(original.props().values());
            assertPrimitiveValues(next.props().values());
        }
    }

    private static void assertPrimitiveValues(Map<String, Object> values) {
        assertEquals(Integer.valueOf(-127), values.get("i8"));
        assertEquals(Integer.valueOf(-32001), values.get("i16"));
        assertEquals(Integer.valueOf(Integer.MIN_VALUE), values.get("i32"));
        assertEquals(Long.valueOf(Long.MIN_VALUE + 1), values.get("i64"));
        assertEquals(0x80000000, Float.floatToRawIntBits((Float) values.get("f32")));
        assertEquals(0x8000000000000000L, Double.doubleToRawLongBits((Double) values.get("f64")));
        assertEquals(0x7ff8000000000123L, Double.doubleToRawLongBits((Double) values.get("nan")));
        assertEquals(Boolean.TRUE, values.get("yes"));
        assertEquals(Boolean.FALSE, values.get("no"));
        assertTrue(values.containsKey("nil"));
        assertTrue(values.containsKey("undef"));
        assertNull(values.get("nil"));
        assertNull(values.get("undef"));
        assertFalse(values.containsKey("missing"));
    }

    @Test
    void widePrimitiveShapeKeepsOnlyObjectReferencesAndSkipsShadowedBoxing() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            int count = 500;
            var fields = new String[count + 3];
            fields[0] = "type"; fields[1] = "key"; fields[2] = "props";
            for (int i = 0; i < count; i++) fields[i + 3] = "p" + i;
            var b = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
            b.put(packet(0, 1).flip());
            define(b, 1, 1, fields);
            text(b, "panel"); text(b, "root");
            b.put((byte) RECORD).putInt(count / 2);
            for (int i = 0; i < count / 2; i++) {
                string(b, fields[i + 3]); b.put((byte) NULL);
            }
            for (int i = 0; i < count; i++) b.put((byte) I32).putInt(1000 + i);
            var original = read(reader, state, b, 1).root();
            assertEquals(count, state.retainedPrimitiveSlots());
            assertEquals(3, state.retainedObjectProjections());
            assertEquals(64, state.projectionCapacity());
            assertEquals(count / 2, state.numericProjections());
            for (int i = 0; i < count; i++) {
                assertTrue(original.props().containsKey(fields[i + 3]));
                assertEquals(i < count / 2 ? null : Integer.valueOf(1000 + i), original.props().get(fields[i + 3]));
            }
            assertEquals(List.of(fields).subList(3, fields.length), new ArrayList<>(original.props().values().keySet()));
            var warm = packet(1, 2);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < fields.length; i++) warm.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, warm, 2).root());
            assertEquals(0, state.numericProjections());
            assertEquals(64, state.projectionCapacity());
            assertEquals(500, state.retainedPrimitiveSlots());
        }
    }

    @Test
    void primitiveCarryAndCrossShapeReuseKeepComplexProjectionIdentity() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var first = packet(0, 1);
            define(first, 1, 1, "type", "key", "children");
            text(first, "panel"); text(first, "root");
            define(first, 2, 2, "type", "key", "number", "object");
            text(first, "panel"); text(first, "child");
            first.put((byte) I64).putLong(9007199254740993L); secondValue(first);
            var original = read(reader, state, first, 1).root().children().getFirst();
            var warm = packet(1, 2);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1).put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
            warm.put((byte) INSTANTIATE_NODE).putInt(2).putInt(2);
            for (int i = 0; i < 4; i++) warm.put((byte) REUSE_SLOT);
            read(reader, state, warm, 2);
            var changed = packet(2, 3);
            define(changed, 3, 1, "type", "key", "children", "tag");
            text(changed, "panel"); text(changed, "root");
            changed.put((byte) REUSE_SUBTREE).putInt(2); text(changed, "changed");
            assertSame(original, read(reader, state, changed, 3).root().children().getFirst());
            assertEquals(1, state.carriedNodes());
            assertEquals(0, state.numericProjections());
            assertEquals(1, state.retainedPrimitiveSlots());
            var reorder = packet(3, 4);
            reorder.put((byte) INSTANTIATE_NODE).putInt(3).putInt(1).put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
            define(reorder, 4, 2, "object", "number", "key", "type");
            secondValue(reorder); reorder.put((byte) I64).putLong(9007199254740993L);
            text(reorder, "child"); text(reorder, "panel"); reorder.put((byte) REUSE_SLOT);
            var next = read(reader, state, reorder, 4).root().children().getFirst();
            assertEquals(Long.valueOf(9007199254740993L), next.props().get("number"));
            assertSame(original.props().get("object"), next.props().get("object"));
            assertEquals(1, state.numericProjections());
            assertEquals(0, state.decodedValues());
            assertEquals(0, state.copiedValuePayloadBytes());
        }
    }

    @Test
    void compactReferenceTableGrowsIndependentlyAndTransientPrimitivesStillProject() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            int count = 192;
            var names = new String[count * 2 + 2];
            names[0] = "type"; names[1] = "key";
            for (int i = 0; i < count; i++) {
                names[2 + 2 * i] = "n" + i;
                names[3 + 2 * i] = "s" + i;
            }
            var first = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
            first.put(packet(0, 1).flip());
            define(first, 1, 1, names); text(first, "panel"); text(first, "root");
            for (int i = 0; i < count; i++) {
                first.put((byte) I32).putInt(2000 + i);
                text(first, "string-" + i);
            }
            var original = read(reader, state, first, 1).root();
            assertEquals(count, state.retainedPrimitiveSlots());
            assertEquals(count + 2, state.retainedObjectProjections());
            assertEquals(256, state.projectionCapacity());
            for (int revision = 2; revision <= 10; revision++) {
                var warm = packet(revision - 1, revision);
                warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
                for (int i = 0; i < names.length; i++) warm.put((byte) REUSE_SLOT);
                assertSame(original, read(reader, state, warm, revision).root());
                assertEquals(0, state.numericProjections());
                assertEquals(count + 2, state.retainedObjectProjections());
                assertEquals(count, state.retainedPrimitiveSlots());
            }
            var smaller = packet(10, 11);
            define(smaller, 2, 1, "key", "type", "n191", "s191");
            text(smaller, "root"); text(smaller, "panel");
            smaller.put((byte) I32).putInt(2191); text(smaller, "string-191");
            var next = read(reader, state, smaller, 11).root();
            assertEquals(Integer.valueOf(2191), next.props().get("n191"));
            assertSame(original.props().get("s191"), next.props().get("s191"));
            assertEquals(3, state.retainedObjectProjections());
            assertEquals(1, state.retainedPrimitiveSlots());
            assertEquals(0, state.decodedValues());
            assertEquals(1, state.numericProjections());
            assertFalse(next.props().containsKey("n190"));

            var ephemeral = packet(11, 12);
            define(ephemeral, 0, 0, "type", "number", "nil");
            text(ephemeral, "panel"); ephemeral.put((byte) I64).putLong(Long.MAX_VALUE);
            ephemeral.put((byte) UNDEFINED);
            var transientRoot = read(reader, state, ephemeral, 12).root();
            assertEquals(Long.valueOf(Long.MAX_VALUE), transientRoot.props().get("number"));
            assertTrue(transientRoot.props().containsKey("nil"));
            assertNull(transientRoot.props().get("nil"));
            assertEquals(1, state.numericProjections());
            assertEquals(0, state.retainedObjectProjections());
            assertEquals(0, state.retainedPrimitiveSlots());
            assertEquals("string-191", original.props().get("s191"));
        }
    }

    @Test
    void nestedTypedVectorsPreserveWidthsAndDetachedLifetime() {
        var reader = new UiScriptResultPacket();
        var state = new Templates();
        try (state) {
            var first = packet(0, 1);
            define(first, 1, 1, "type", "key", "data");
            text(first, "panel"); text(first, "root");
            first.put((byte) RECORD).putInt(4);
            string(first, "numbers"); first.put((byte) ARRAY).putInt(256);
            for (int i = 0; i < 256; i++) first.put((byte) I32).putInt(10_000 + i);
            string(first, "mixed"); first.put((byte) ARRAY).putInt(13);
            text(first, "start"); first.put((byte) NULL).put((byte) UNDEFINED);
            first.put((byte) I8).put((byte) -128).put((byte) I16).putShort((short) -32000);
            first.put((byte) I32).putInt(Integer.MIN_VALUE).put((byte) I64).putLong(Long.MIN_VALUE + 1);
            first.put((byte) F32).putInt(0x80000000).put((byte) F64).putLong(0x7ff8000000000123L);
            first.put((byte) TRUE).put((byte) FALSE).put((byte) BIGINT);
            string(first, "18446744073709551615"); text(first, "end");
            string(first, "nil"); first.put((byte) NULL);
            string(first, "undef"); first.put((byte) UNDEFINED);
            var original = read(reader, state, first, 1).root();
            assertEquals(268, state.nestedPrimitiveValues());
            assertEquals(5, state.nestedObjectValues());
            var data = (Map<?, ?>) original.props().get("data");
            var numbers = (List<?>) data.get("numbers");
            var mixed = (List<?>) data.get("mixed");
            assertEquals(256, numbers.size());
            assertEquals(10_000, numbers.getFirst());
            assertEquals(10_255, numbers.getLast());
            assertEquals(List.of("numbers", "mixed", "nil", "undef"), new ArrayList<>(data.keySet()));
            assertTrue(data.containsKey("nil")); assertTrue(data.containsKey("undef"));
            assertFalse(data.containsKey("absent")); assertNull(data.get("nil")); assertNull(data.get("undef"));
            assertEquals("start", mixed.get(0)); assertNull(mixed.get(1)); assertNull(mixed.get(2));
            assertEquals(Integer.valueOf(-128), mixed.get(3));
            assertEquals(Integer.valueOf(-32000), mixed.get(4));
            assertEquals(Integer.valueOf(Integer.MIN_VALUE), mixed.get(5));
            assertEquals(Long.valueOf(Long.MIN_VALUE + 1), mixed.get(6));
            assertEquals(0x80000000, Float.floatToRawIntBits((float) mixed.get(7)));
            assertEquals(0x7ff8000000000123L, Double.doubleToRawLongBits((double) mixed.get(8)));
            assertEquals(Boolean.TRUE, mixed.get(9)); assertEquals(Boolean.FALSE, mixed.get(10));
            assertEquals(new BigInteger("18446744073709551615"), mixed.get(11));
            assertEquals("end", mixed.get(12));
            assertThrows(UnsupportedOperationException.class, () -> numbers.clear());
            assertThrows(UnsupportedOperationException.class, () -> data.clear());
            assertThrows(UnsupportedOperationException.class, () -> data.keySet().remove("absent"));

            var warm = packet(1, 2);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, warm, 2).root());
            assertEquals(0, state.nestedPrimitiveValues()); assertEquals(0, state.nestedObjectValues());
            var reset = packet(0, 3);
            define(reset, 1, 1, "type"); text(reset, "panel"); read(reader, state, reset, 3);
            state.close();
            // Neither the packet nor the retired native pages are a lifetime dependency.
            for (int i = HEADER_BYTES; i < first.capacity(); i++) first.put(i, (byte) 0);
            assertEquals(10_255, numbers.getLast());
            assertEquals(Long.valueOf(Long.MIN_VALUE + 1), mixed.get(6));
            assertEquals(0x7ff8000000000123L, Double.doubleToRawLongBits((double) mixed.get(8)));
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                assertEquals(10_255, numbers.getLast());
                assertEquals(Long.valueOf(Long.MIN_VALUE + 1), mixed.get(6));
                assertTrue(data.containsKey("undef"));
            }).join();
        }
    }

    @Test
    void wideRecordLookupIsCollisionSafeOrderedAndRejectsDuplicateKeys() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var b = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
            b.put(packet(0, 1).flip());
            define(b, 1, 1, "type", "key", "data"); text(b, "panel"); text(b, "root");
            b.put((byte) RECORD).putInt(64);
            var expected = new java.util.LinkedHashMap<String, Object>();
            for (int i = 63; i >= 0; i--) {
                var key = new StringBuilder();
                for (int bit = 0; bit < 6; bit++) key.append((i & (1 << bit)) == 0 ? "Aa" : "BB");
                String name = key.toString(); string(b, name);
                b.put((byte) I32).putInt(1000 + i); expected.put(name, 1000 + i);
            }
            var original = read(reader, state, b, 1).root();
            @SuppressWarnings("unchecked") var actual = (Map<String, Object>) original.props().get("data");
            assertEquals(1, expected.keySet().stream().map(String::hashCode).distinct().count());
            assertEquals(new ArrayList<>(expected.keySet()), new ArrayList<>(actual.keySet()));
            assertEquals(new ArrayList<>(expected.values()), new ArrayList<>(actual.values()));
            assertEquals(expected, actual); assertEquals(actual, expected);
            assertEquals(expected.hashCode(), actual.hashCode());
            for (var entry : expected.entrySet()) assertEquals(entry.getValue(), actual.get(entry.getKey()));
            assertFalse(actual.containsKey("missing")); assertNull(actual.get(null));
            assertTrue(actual.entrySet().contains(expected.entrySet().iterator().next()));
            assertThrows(UnsupportedOperationException.class, () -> actual.computeIfAbsent("absent", k -> 0));
            assertThrows(UnsupportedOperationException.class, () -> actual.entrySet().iterator().next().setValue(0));
            assertThrows(UnsupportedOperationException.class, () -> actual.values().remove(0));

            for (int count : new int[]{2, 12}) {
                var bad = packet(1, 2);
                bad.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
                bad.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
                bad.put((byte) RECORD).putInt(count);
                for (int i = 0; i < count; i++) {
                    string(bad, "key-" + (i == count - 1 ? 0 : i)); bad.put((byte) NULL);
                }
                assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, bad, 2));
                assertEquals(1, state.revision()); assertEquals(64, state.nestedPrimitiveValues());
            }
            var warm = packet(1, 3);
            warm.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < 3; i++) warm.put((byte) REUSE_SLOT);
            assertSame(original, read(reader, state, warm, 3).root());
            assertEquals(expected, actual);
        }
    }

    @Test
    void vectorBuilderTransfersOnlyItsCompletedDetachedStorage() {
        var objects = new UiScriptValueVector.Builder(2);
        objects.object("a"); objects.object("b");
        var objectVector = objects.finish();
        assertEquals(2, objectVector.referenceCount());
        assertEquals(List.of("a", "b"), objectVector.list());
        assertThrows(IllegalStateException.class, objects::finish);
        assertThrows(IllegalStateException.class, () -> objects.object("c"));

        var flags = new UiScriptValueVector.Builder(4);
        flags.primitive(NULL, 0); flags.primitive(UNDEFINED, 0);
        flags.primitive(TRUE, 0); flags.primitive(FALSE, 0);
        var flagVector = flags.finish();
        assertEquals(0, flagVector.referenceCount());
        assertEquals(java.util.Arrays.asList(null, null, true, false), flagVector.list());
        assertThrows(UnsupportedOperationException.class, () -> flagVector.list().set(0, null));

        var mixed = new UiScriptValueVector.Builder(6);
        mixed.primitive(NULL, 0); mixed.object("one"); mixed.primitive(I64, Long.MAX_VALUE);
        mixed.object("two"); mixed.primitive(F64, Long.MIN_VALUE); mixed.primitive(FALSE, 0);
        var mixedVector = mixed.finish();
        assertEquals(2, mixedVector.referenceCount());
        assertEquals(java.util.Arrays.asList(null, "one", Long.MAX_VALUE, "two", -0.0, false), mixedVector.list());
        var empty = new UiScriptValueVector.Builder(0).finish();
        assertTrue(empty.list().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> empty.list().clear());
        var partial = new UiScriptValueVector.Builder(1);
        assertThrows(IllegalStateException.class, partial::finish);
    }

    @Test
    void packedExplicitRecordsKeepPropertyStyleAndEventPrecedence() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var b = packet(0, 1);
            define(b, 1, 1, "type", "key", "width", "onClick", "custom", "props", "style", "events", "meta");
            text(b, "panel"); text(b, "root"); b.put((byte) I32).putInt(10); text(b, "newAction");
            b.put((byte) I32).putInt(1234);
            b.put((byte) RECORD).putInt(2);
            string(b, "custom"); b.put((byte) NULL); string(b, "value"); b.put((byte) I64).putLong(Long.MAX_VALUE);
            b.put((byte) RECORD).putInt(1); string(b, "width"); b.put((byte) I32).putInt(20);
            b.put((byte) RECORD).putInt(1); string(b, "click"); text(b, "oldAction");
            b.put((byte) RECORD).putInt(1); string(b, "data");
            b.put((byte) ARRAY).putInt(2).put((byte) I32).putInt(42).put((byte) TRUE);
            var result = read(reader, state, b, 1).root();
            assertEquals(List.of("custom", "value"), new ArrayList<>(result.props().values().keySet()));
            assertNull(result.props().get("custom")); assertTrue(result.props().containsKey("custom"));
            assertEquals(Long.valueOf(Long.MAX_VALUE), result.props().get("value"));
            assertEquals(20, result.inlineStyle().values().get("width"));
            assertEquals("newAction", result.events().get("click"));
            assertEquals(List.of(42, true), result.metadata().get("data"));
            assertEquals(5, state.nestedPrimitiveValues()); assertEquals(2, state.nestedObjectValues());
            assertFalse(result.props().containsKey("width")); assertFalse(result.props().containsKey("onClick"));
        }
    }

    @Test
    void trackedDependenciesAndOversizedNestedPayloadsUseTheSameTypedDecoder() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            var b = ByteBuffer.allocateDirect(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
            b.put(packet(0, 1).flip()).putInt(12, 2);
            define(b, 1, 1, "type", "key", "data"); text(b, "panel"); text(b, "root");
            b.put((byte) ARRAY).putInt(10_000);
            for (int i = 0; i < 10_000; i++) b.put((byte) I32).putInt(100_000 + i);
            b.put((byte) ARRAY).putInt(2);
            b.put((byte) ARRAY).putInt(2); text(b, "value");
            b.put((byte) ARRAY).putInt(2); text(b, "props"); text(b, "data");
            b.put((byte) ARRAY).putInt(2); text(b, "has");
            b.put((byte) ARRAY).putInt(1); text(b, "width");
            int size = b.position(); b.putInt(8, size).putInt(52, size - HEADER_BYTES).position(0);
            var result = reader.read(b, 1, 2, state.revision(), 1, state, true);
            assertEquals(List.of(new UiScriptDependencies.Dependency("value", List.of("props", "data")),
                    new UiScriptDependencies.Dependency("has", List.of("width"))), result.dependencies());
            assertEquals(10_000, state.nestedPrimitiveValues());
            assertEquals(9, state.nestedObjectValues());
            assertEquals(2, state.retainedObjectProjections()); // array exceeds slot retention budget
            var data = (List<?>) result.root().props().get("data");
            assertEquals(109_999, data.getLast());

            for (int badCount : new int[]{MAX_VALUES + 1, 4}) {
                var bad = packet(1, 2);
                bad.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
                bad.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
                bad.put((byte) ARRAY).putInt(badCount).put((byte) I64).putInt(17);
                assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, bad, 2));
                assertEquals(1, state.revision()); assertEquals(10_000, state.nestedPrimitiveValues());
            }
            var tooDeep = packet(1, 2);
            tooDeep.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            tooDeep.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
            for (int i = 0; i <= MAX_DEPTH; i++) tooDeep.put((byte) ARRAY).putInt(1);
            tooDeep.put((byte) NULL);
            assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, tooDeep, 2));
            assertEquals(1, state.revision());
            state.close(); assertEquals(109_999, data.getLast());
        }
    }

    private static ByteBuffer largePacket(long base, long revision) {
        return ByteBuffer.allocateDirect(512 * 1024).order(ByteOrder.LITTLE_ENDIAN)
                .put(packet(base, revision).flip());
    }

    private static void reuseBranch(ByteBuffer b, int handle) {
        b.put((byte) REUSE_SUBTREE).putInt(handle);
    }

    private static void oversizedNumbers(ByteBuffer b, int first) {
        b.put((byte) ARRAY).putInt(1000);
        for (int i = 0; i < 1000; i++) b.put((byte) I32).putInt(first + i);
    }

    @Test
    void oversizedFieldsCarryWithoutWireReplayAndPreserveMixedChildren() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            for (long revision = 1; revision <= 2; revision++) {
                var b = largePacket(revision - 1, revision);
                b.put((byte) ARRAY).putInt(2);
                if (revision == 1) define(b, 1, 1, "type", "key", "data", "children");
                else b.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
                text(b, "panel"); text(b, "branch"); oversizedNumbers(b, 1000);
                b.put((byte) ARRAY).putInt(3); text(b, "literal");
                if (revision == 1) define(b, 2, 2, "type", "key", "data");
                else b.put((byte) INSTANTIATE_NODE).putInt(2).putInt(2);
                text(b, "panel"); text(b, "leaf"); oversizedNumbers(b, 2000);
                b.put((byte) INSTANTIATE_NODE).putInt(2).putInt(0);
                text(b, "panel"); text(b, ""); b.put((byte) NULL);
                b.put((byte) INSTANTIATE_NODE).putInt(2).putInt(3);
                text(b, "panel"); text(b, "other"); b.put((byte) I32).putInt(3);
                var result = read(reader, state, b, revision).root();
                if (revision == 2) {
                    var original = result.children().getFirst();
                    var changed = packet(2, 3);
                    changed.put((byte) ARRAY).putInt(2); reuseBranch(changed, 1);
                    changed.put((byte) INSTANTIATE_NODE).putInt(2).putInt(3);
                    changed.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT).put((byte) I32).putInt(4);
                    var next = read(reader, state, changed, 3).root();
                    assertSame(original, next.children().getFirst());
                    assertEquals(1999, ((List<?>) original.props().get("data")).getLast());
                    assertEquals("literal", original.children().getFirst().props().get("text"));
                    assertEquals(2999, ((List<?>) original.children().get(1).props().get("data")).getLast());
                    assertTrue(original.children().getLast().props().containsKey("data"));
                    assertEquals(2, state.carriedNodes());
                    assertEquals(2, state.carriedUncacheableSlots());
                    assertEquals(0, state.replayedNodes());
                    assertEquals(1, state.visitedNodes());
                    assertEquals(0, state.nestedPrimitiveValues());
                    assertEquals(1, state.decodedValues());
                    assertEquals(1, state.loweredNodes());
                    assertEquals(3, state.handleCount());
                    int slotBytes = state.slotBytes(), subtreeBytes = state.subtreeBytes();

                    var duplicate = packet(3, 4);
                    duplicate.put((byte) ARRAY).putInt(2); reuseBranch(duplicate, 1); reuseBranch(duplicate, 1);
                    assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, duplicate, 4));
                    var wrongScope = packet(3, 4);
                    reuseBranch(wrongScope, 2);
                    assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, wrongScope, 4));
                    var deep = packet(3, 4);
                    for (int i = 0; i < MAX_DEPTH - 2; i++) deep.put((byte) ARRAY).putInt(1);
                    reuseBranch(deep, 1);
                    assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, deep, 4));
                    assertEquals(3, state.revision());
                    assertEquals(slotBytes, state.slotBytes()); assertEquals(subtreeBytes, state.subtreeBytes());
                    assertEquals(2, state.carriedUncacheableSlots());

                    var tracked = packet(3, 5).putInt(12, 2);
                    tracked.put((byte) ARRAY).putInt(1); reuseBranch(tracked, 1);
                    tracked.put((byte) ARRAY).putInt(0);
                    int size = tracked.position(); tracked.putInt(8, size).putInt(52, size - HEADER_BYTES).position(0);
                    var recovered = reader.read(tracked, 1, 2, 3, 5, state, true);
                    assertSame(original, recovered.root().children().getFirst());
                    assertEquals(List.of(), recovered.dependencies());
                    assertEquals(2, state.carriedUncacheableSlots());
                    assertEquals(0, state.replayedNodes());
                    assertEquals(0, state.visitedNodes());
                    assertEquals(2, state.handleCount());
                    state.close();
                    assertEquals(1999, ((List<?>) original.props().get("data")).getLast());
                }
            }
        }
    }

    private static void pressureFields(ByteBuffer b, int handle) {
        text(b, "panel"); text(b, "key-" + handle);
        b.put((byte) ARRAY).putInt(3500);
        for (int i = 0; i < 3500; i++) b.put((byte) NULL);
    }

    @Test
    void temporaryPressureStillReplaysAndReadmitsSlotsWithoutReloweringOutput() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            for (long revision = 1; revision <= 2; revision++) {
                var b = largePacket(revision - 1, revision);
                b.put((byte) ARRAY).putInt(72);
                for (int handle = 1; handle <= 72; handle++) {
                    if (revision == 1 && handle == 1) define(b, 1, handle, "type", "key", "data");
                    else b.put((byte) INSTANTIATE_NODE).putInt(1).putInt(handle);
                    pressureFields(b, handle);
                }
                var root = read(reader, state, b, revision).root();
                if (revision == 2) {
                    var original = root.children().getFirst();
                    var pressure = largePacket(2, 3);
                    pressure.put((byte) ARRAY).putInt(73);
                    pressure.put((byte) REUSE_CHILD_RUN).putInt(2).putInt(71);
                    pressure.put((byte) INSTANTIATE_NODE).putInt(1).putInt(73); pressureFields(pressure, 73);
                    reuseBranch(pressure, 1);
                    var last = read(reader, state, pressure, 3).root().children().getLast();
                    assertSame(original, last);
                    assertEquals(1, state.replayedNodes());
                    assertEquals(0, state.carriedUncacheableSlots());
                    assertEquals(71, state.carriedNodes());

                    var recovery = packet(3, 4); reuseBranch(recovery, 1);
                    var next = read(reader, state, recovery, 4).root();
                    assertSame(original, next);
                    assertEquals(1, state.replayedNodes());
                    assertEquals(0, state.loweredNodes());
                    assertEquals(3500, state.nestedPrimitiveValues());
                    assertEquals(0, state.copiedSubtreePayloadBytes());
                    assertTrue(state.slotBytes() > 3500);
                    assertEquals(3, state.retainedObjectProjections());
                    assertEquals(3500, ((List<?>) next.props().get("data")).size());

                    var retained = packet(4, 5);
                    retained.put((byte) ARRAY).putInt(1); reuseBranch(retained, 1);
                    assertSame(original, read(reader, state, retained, 5).root().children().getFirst());
                    assertEquals(0, state.replayedNodes());
                    assertEquals(1, state.carriedNodes());
                    assertEquals(0, state.carriedUncacheableSlots());
                }
            }
        }
    }

    @Test
    void carryCertificateDistinguishesPermanentSlotLimitFromCacheEligibleField() {
        var reader = new UiScriptResultPacket();
        try (var state = new Templates()) {
            for (long revision = 1; revision <= 2; revision++) {
                var b = largePacket(revision - 1, revision);
                b.put((byte) ARRAY).putInt(1);
                if (revision == 1) define(b, 1, 1, "type", "key", "small", "large");
                else b.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
                text(b, "panel"); text(b, "root");
                // Array tag + count + null tags: exactly 4096 and 4097 bytes.
                for (int count : new int[]{MAX_CACHED_SLOT_BYTES - 5, MAX_CACHED_SLOT_BYTES - 4}) {
                    b.put((byte) ARRAY).putInt(count);
                    for (int i = 0; i < count; i++) b.put((byte) NULL);
                }
                read(reader, state, b, revision);
            }
            assertEquals(3, state.retainedObjectProjections());
            var carried = packet(2, 3);
            carried.put((byte) ARRAY).putInt(1); reuseBranch(carried, 1);
            var original = read(reader, state, carried, 3).root().children().getFirst();
            assertEquals(1, state.carriedUncacheableSlots());
            assertEquals(3, state.reusedValues());
            assertEquals(0, state.replayedNodes());
            assertEquals(MAX_CACHED_SLOT_BYTES - 5, ((List<?>) original.props().get("small")).size());
            assertEquals(MAX_CACHED_SLOT_BYTES - 4, ((List<?>) original.props().get("large")).size());

            var invalid = packet(3, 4);
            invalid.put((byte) ARRAY).putInt(1);
            invalid.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < 4; i++) invalid.put((byte) REUSE_SLOT);
            assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, state, invalid, 4));
            assertEquals(3, state.revision());

            var smaller = packet(3, 5);
            smaller.put((byte) ARRAY).putInt(1);
            smaller.put((byte) INSTANTIATE_NODE).putInt(1).putInt(1);
            for (int i = 0; i < 3; i++) smaller.put((byte) REUSE_SLOT);
            smaller.put((byte) I32).putInt(42);
            var changed = read(reader, state, smaller, 5).root().children().getFirst();
            assertNotSame(original, changed);
            assertEquals(42, changed.props().get("large"));
            var again = packet(5, 6);
            again.put((byte) ARRAY).putInt(1); reuseBranch(again, 1);
            assertSame(changed, read(reader, state, again, 6).root().children().getFirst());
            assertEquals(0, state.carriedUncacheableSlots());
            assertEquals(4, state.reusedValues());
            assertEquals(0, state.replayedNodes());
        }
    }
    @Test
    void narrowVectorsPromoteOnlyForWideValuesAndCompareWithoutBoxedEntries() {
        var narrow = new UiScriptValueVector.Builder(10000);
        var duplicate = new UiScriptValueVector.Builder(10000);
        for (int i = 0; i < 10000; i++) {
            narrow.primitive(I32, i - 5000); duplicate.primitive(I32, i - 5000);
        }
        var a = narrow.finish(); var b = duplicate.finish();
        assertEquals(40000, a.wordStorageBytes());
        assertEquals(0, a.referenceCount());
        assertEquals(a.list(), b.list());
        assertEquals(a.list().hashCode(), b.list().hashCode());
        assertEquals(java.util.stream.IntStream.range(-5000, 5000).boxed().toList(), a.list());
        var mixed = new UiScriptValueVector.Builder(6);
        mixed.object("a"); mixed.primitive(I32, Integer.MIN_VALUE);
        mixed.primitive(F32, 0x80000000); mixed.primitive(I64, Long.MAX_VALUE);
        mixed.primitive(F64, 0x7ff8000000000123L); mixed.primitive(UNDEFINED, 0);
        var wide = mixed.finish();
        assertEquals(48, wide.wordStorageBytes());
        var expected = java.util.Arrays.asList("a", Integer.MIN_VALUE, -0.0f, Long.MAX_VALUE, Double.NaN, null);
        assertEquals(expected, wide.list()); assertEquals(wide.list(), expected);
        assertEquals(expected.hashCode(), wide.list().hashCode());
        var same = new UiScriptValueVector.Builder(6);
        same.object("a"); same.primitive(I32, Integer.MIN_VALUE);
        same.primitive(F32, 0x80000000); same.primitive(I64, Long.MAX_VALUE);
        same.primitive(F64, 0x7ff8000000000042L); same.primitive(NULL, 0);
        assertEquals(wide.list(), same.finish().list());
        assertThrows(UnsupportedOperationException.class, () -> a.list().addAll(List.of()));
        assertThrows(UnsupportedOperationException.class, () -> a.list().removeIf(x -> false));
        assertThrows(UnsupportedOperationException.class, () -> a.list().reversed().clear());
        assertThrows(UnsupportedOperationException.class, () -> a.list().subList(0, 0).clear());
    }

    @Test
    void typedRecordEqualityRespectsJavaNumericTypesOrderAndSignedZero() {
        var left = new UiScriptValueVector.Builder(4);
        left.primitive(I8, -5); left.primitive(F32, 0x80000000); left.primitive(F64, 0x7ff8000000000042L); left.primitive(NULL, 0);
        var a = new UiScriptValueVector.Record(new String[]{"i", "f", "d", "nil"}, left.finish());
        var right = new UiScriptValueVector.Builder(4);
        right.primitive(UNDEFINED, 0); right.primitive(F64, 0x7ff8000000000123L);
        right.primitive(I32, -5); right.primitive(F32, 0x80000000);
        var b = new UiScriptValueVector.Record(new String[]{"nil", "d", "i", "f"}, right.finish());
        assertEquals(a, b); assertEquals(b, a); assertEquals(a.hashCode(), b.hashCode());
        var expected = new java.util.HashMap<String, Object>();
        expected.put("i", -5); expected.put("f", -0.0f); expected.put("d", Double.NaN); expected.put("nil", null);
        assertEquals(expected, a); assertEquals(a, expected); assertEquals(expected.hashCode(), a.hashCode());
        expected.put("i", -5L); assertFalse(a.equals(expected));
        expected.put("i", -5); expected.put("f", 0.0f); assertFalse(a.equals(expected));
    }

}
