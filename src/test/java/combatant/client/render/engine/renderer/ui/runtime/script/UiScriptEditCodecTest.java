/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEditCodec.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptEditCodecTest {
    private static final long GENERATION = 1, INSTANCE = 2, REVISION = 3, BINDING = 9007199254740993L;

    private static ByteBuffer packet(int op, int tag, int units, long operand, long bits) {
        var b = ByteBuffer.allocate(EDIT_HEADER_BYTES + units * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, EDIT_MAGIC).putShort(4, (short) EDIT_VERSION);
        b.put(6, (byte) op).put(7, (byte) tag).putInt(8, b.capacity()).putInt(12, units);
        b.putLong(16, GENERATION).putLong(24, INSTANCE).putLong(32, REVISION);
        b.putLong(40, op == 0 ? 0 : BINDING).putLong(48, op == 0 ? 0 : 7).putLong(56, operand).putLong(64, bits);
        return b;
    }

    private static UiSettingEditCommand read(ByteBuffer b) { return UiScriptEditCodec.read(b, GENERATION, INSTANCE, REVISION); }

    @Test void noCommandAndEachOperationHaveExactIdentity() {
        assertNull(read(packet(0, NULL, 0, 0, 0)));
        assertEquals(new UiSettingEditCommand.Begin(BINDING, 7, 0), read(packet(1, NULL, 0, 0, 0)));
        assertEquals(new UiSettingEditCommand.Commit(BINDING, 7, 6), read(packet(3, NULL, 0, 6, 0)));
        assertEquals(new UiSettingEditCommand.Cancel(BINDING, 7, 6), read(packet(4, NULL, 0, 6, 0)));
    }

    @Test void atomicProposalUsesRevisionOperandAndPreservesWireBounds() {
        assertEquals(new UiSettingEditCommand.Apply(BINDING, 7, 0, new UiSettingEditCommand.Bool(true)),
                read(packet(5, TRUE, 0, 0, 0)));
        assertEquals(new UiSettingEditCommand.Apply(BINDING, 7, Long.MAX_VALUE, null),
                read(packet(5, NULL, 0, Long.MAX_VALUE, 0)));
        var b = group(new String[]{"a", "b"}, new int[]{1, 0});
        b.put(6, (byte) 5).putLong(56, 0);
        assertEquals(new UiSettingEditCommand.Apply(BINDING, 7, 0,
                new UiSettingEditCommand.BooleanGroup(java.util.Map.of("a", true, "b", false))), read(b));
        assertThrows(IllegalArgumentException.class, () -> read(packet(5, TRUE, 0, -1, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(5, ARRAY, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(5, I64, 1, 0, 7)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(5, NULL, 0, 0, 0).putShort(4, (short) 2)));
    }

    @Test void colorTagPreservesAllBitsAndRejectsReservedPayload() {
        assertEquals(new UiSettingEditCommand.Apply(BINDING, 7, 0,
                new UiSettingEditCommand.Color(0x80123456, true)),
                read(packet(5, COLOR, 0, 0, (1L << 32) | 0x80123456L)));
        assertEquals(new UiSettingEditCommand.Preview(BINDING, 7, 6,
                new UiSettingEditCommand.Color(-1, false)), read(packet(2, COLOR, 0, 6, 0xFFFFFFFFL)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, COLOR, 0, 6, 1L << 33)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, COLOR, 1, 6, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(5, COLOR, 0, 0, 0)
                .putShort(4, (short) 3)));
    }

    @Test void exactScalarWidthsAndInvalidPreviewRemainDistinct() {
        assertEquals(new UiSettingEditCommand.Preview(BINDING, 7, 6, null), read(packet(2, NULL, 0, 6, 0)));
        assertEquals(new UiSettingEditCommand.Preview(BINDING, 7, 6, new UiSettingEditCommand.Bool(false)), read(packet(2, FALSE, 0, 6, 0)));
        assertEquals(new UiSettingEditCommand.Preview(BINDING, 7, 6, new UiSettingEditCommand.Int32(Integer.MIN_VALUE)),
                read(packet(2, I32, 0, 6, Integer.toUnsignedLong(Integer.MIN_VALUE))));
        assertEquals(new UiSettingEditCommand.Preview(BINDING, 7, 6, new UiSettingEditCommand.Int64(Long.MIN_VALUE)),
                read(packet(2, I64, 0, 6, Long.MIN_VALUE)));
        var f = (UiSettingEditCommand.Preview) read(packet(2, F32, 0, 6, Integer.toUnsignedLong(Float.floatToRawIntBits(-0.0f))));
        assertEquals(Float.floatToRawIntBits(-0.0f), Float.floatToRawIntBits(((UiSettingEditCommand.Float32) f.value()).value()));
        var d = (UiSettingEditCommand.Preview) read(packet(2, F64, 0, 6, Double.doubleToRawLongBits(Double.POSITIVE_INFINITY)));
        assertEquals(Double.POSITIVE_INFINITY, ((UiSettingEditCommand.Float64) d.value()).value());
    }

    @Test void textIsDetachedAndPreservesUnpairedUtf16() {
        var b = packet(2, STRING, 3, 6, 0);
        char[] chars = {(char) 0xd800, 0, (char) 0xdfff};
        for (int i = 0; i < chars.length; i++) b.putChar(EDIT_HEADER_BYTES + 2 * i, chars[i]);
        var command = (UiSettingEditCommand.Preview) read(b);
        b.putChar(EDIT_HEADER_BYTES, 'x');
        assertEquals(new UiSettingEditCommand.Text(new String(chars)), command.value());
        assertEquals(new UiSettingEditCommand.Text(""), ((UiSettingEditCommand.Preview) read(packet(2, STRING, 0, 6, 0))).value());
    }

    @Test void rejectsStaleAndTruncatedHeadersBeforeCreatingCommand() {
        var b = packet(1, NULL, 0, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> UiScriptEditCodec.read(b, GENERATION + 1, INSTANCE, REVISION));
        assertThrows(IllegalArgumentException.class, () -> UiScriptEditCodec.read(b, GENERATION, INSTANCE + 1, REVISION));
        assertThrows(IllegalArgumentException.class, () -> UiScriptEditCodec.read(b, GENERATION, INSTANCE, REVISION + 1));
        assertThrows(IllegalArgumentException.class, () -> read(b.duplicate().limit(EDIT_HEADER_BYTES - 1)));
        assertThrows(IllegalArgumentException.class, () -> read(b.putInt(8, Integer.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> read(b.putInt(8, EDIT_HEADER_BYTES).putInt(12, Integer.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(1, NULL, 0, 0, 0).putInt(0, MAGIC)));
    }

    @Test void rejectsNoncanonicalUnusedPayloadAndUnknownTags() {
        assertThrows(IllegalArgumentException.class, () -> read(packet(0, TRUE, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(1, I32, 0, 0, 1)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, I32, 0, 6, 1L << 32)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, F32, 0, 6, 1L << 32)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, ARRAY, 0, 6, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, I64, 1, 6, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, STRING, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(9, NULL, 0, 1, 0)));
    }

    private static ByteBuffer group(String[] keys, int[] flags) {
        int units = 0;
        for (String key : keys) units += key.length() + 2;
        var b = packet(2, BOOLEAN_GROUP, units, 6, keys.length);
        int offset = EDIT_HEADER_BYTES;
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            b.putChar(offset, (char) key.length()); offset += 2;
            for (int j = 0; j < key.length(); j++, offset += 2) b.putChar(offset, key.charAt(j));
            b.putChar(offset, (char) flags[i]); offset += 2;
        }
        return b;
    }

    @Test void boundedGroupResponsePreservesOrderAndDetachesFromTheBuffer() {
        var b = group(new String[]{"b", "a", "__proto__"}, new int[]{1, 0, 1});
        var command = (UiSettingEditCommand.Preview) read(b);
        var value = (UiSettingEditCommand.BooleanGroup) command.value();
        assertEquals(java.util.List.of("b", "a", "__proto__"), java.util.List.copyOf(value.values().keySet()));
        assertEquals(java.util.Map.of("b", true, "a", false, "__proto__", true), value.values());
        b.putChar(EDIT_HEADER_BYTES + 2, 'x');
        assertTrue(value.values().containsKey("b"));
        assertThrows(UnsupportedOperationException.class, () -> value.values().put("a", true));
        var empty = (UiSettingEditCommand.Preview) read(group(new String[0], new int[0]));
        assertTrue(((UiSettingEditCommand.BooleanGroup) empty.value()).values().isEmpty());
        String[] keys = new String[UiSettingEditCommand.BooleanGroup.MAX_OPTIONS];
        for (int i = 0; i < keys.length; i++) keys[i] = String.format(java.util.Locale.ROOT, "%0256d", i);
        var max = group(keys, new int[keys.length]);
        assertEquals(EDIT_HEADER_BYTES + 2 * keys.length * (UiSettingEditCommand.BooleanGroup.MAX_KEY_UNITS + 2),
                max.capacity());
        assertTrue(max.capacity() <= MAX_RESPONSE_BYTES);
        assertEquals(keys.length, ((UiSettingEditCommand.BooleanGroup) ((UiSettingEditCommand.Preview) read(max)).value()).values().size());
    }

    @Test void malformedGroupWireAndInvalidGroupProposalRemainDistinct() {
        var duplicate = (UiSettingEditCommand.Preview) read(group(new String[]{"a", "a"}, new int[]{0, 1}));
        assertNull(duplicate.value());
        assertNull(((UiSettingEditCommand.Preview) read(group(new String[]{" "}, new int[]{1}))).value());
        assertThrows(IllegalArgumentException.class, () -> read(group(new String[]{"a"}, new int[]{2})));
        assertThrows(IllegalArgumentException.class, () -> read(group(new String[]{"a"}, new int[]{1}).putLong(64, 2)));
        assertThrows(IllegalArgumentException.class, () -> read(group(new String[]{"a"}, new int[]{1}).putLong(64, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(group(new String[]{"a"}, new int[]{1}).putChar(EDIT_HEADER_BYTES, (char) 257)));
        assertThrows(IllegalArgumentException.class, () -> read(group(new String[]{"a"}, new int[]{1}).limit(EDIT_HEADER_BYTES + 4)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, STRING, UiSettingEditCommand.MAX_TEXT_UNITS + 1, 6, 0)));
        assertThrows(IllegalArgumentException.class, () -> read(packet(2, BOOLEAN_GROUP, 0, 6, 257)));
    }
}
