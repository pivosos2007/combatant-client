/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptInputDeltaTest {
    private static UiScriptDataStore store(int fields) {
        var schema = new UiScriptDataStore.Field[fields];
        for (int i = 0; i < fields; i++) schema[i] = new UiScriptDataStore.Field("field" + i, INT);
        var store = new UiScriptDataStore(new UiScriptDataStore.Schema(schema));
        try (var update = store.begin(0)) {
            for (int i = 0; i < fields; i++) update.setInt(i, 1000 + i);
            update.commit();
        }
        return store;
    }

    private static ByteBuffer encode(Map<String, Object> values, InputBase base, long ack, long rev, boolean confirm) {
        return encode(values, base, ack, rev, confirm, null);
    }

    private static ByteBuffer encode(Map<String, Object> values, InputBase base, long ack, long rev,
                                     boolean confirm, Map<String, Object> metadata) {
        var packet = new UiScriptPacket();
        var ctx = new UiScriptRenderContext(rev, 0.125, 0.01, 320, 240, UiProps.fromDetachedSnapshot(values), metadata);
        packet.prepareForLane(ctx, 1, 2, ack, rev, base);
        base.clear();
        try {
            var bytes = ByteBuffer.allocateDirect(packet.size()).order(ByteOrder.LITTLE_ENDIAN);
            packet.write(bytes);
            if (confirm) packet.confirmInput(base);
            return bytes;
        } finally { packet.clear(); }
    }

    @Test
    void writesOnlyChangedOrdinalsAcrossCoalescedRevisions() {
        var source = store(512);
        var base = new InputBase();
        var first = encode(source.snapshot(), base, 0, 1, true);
        assertEquals(TYPED_CONTEXT_SCHEMA, first.getShort(6));
        assertEquals(0, first.getLong(56));
        assertEquals(source.snapshot().packetBytes(), first.limit());
        try (var update = source.begin(1)) { update.setInt(70, 7000); update.commit(); }
        try (var update = source.begin(2)) { update.setInt(99, 9900); update.commit(); }
        var delta = encode(source.snapshot(), base, 1, 7, true);
        assertEquals(TYPED_CONTEXT_SCHEMA, delta.getShort(6));
        assertEquals(1, delta.getLong(56));
        assertEquals(118, delta.limit());
        assertEquals(2, delta.getInt(96));
        assertEquals(70, delta.getInt(100));
        assertEquals(I32, delta.get(104));
        assertEquals(7000, delta.getInt(105));
        assertEquals(99, delta.getInt(109));
        assertEquals(9900, delta.getInt(114));
        var same = encode(source.snapshot(), base, 7, 8, true);
        assertEquals(7, same.getLong(56));
        assertEquals(100, same.limit());
        assertEquals(0, same.getInt(96));
    }

    @Test
    void requiresFullSeedForChangedShapeSourceOrFailedAcknowledgment() {
        var source = store(8);
        var base = new InputBase();
        encode(source.snapshot(), base, 0, 1, true);
        try (var update = source.begin(1)) { update.remove(0); update.commit(); }
        assertEquals(0, encode(source.snapshot(), base, 1, 2, true).getLong(56));
        var other = store(8);
        assertEquals(0, encode(other.snapshot(), base, 2, 3, true).getLong(56));
        assertEquals(0, encode(other.snapshot(), base, 1, 4, true).getLong(56));
        assertEquals(4, encode(other.snapshot(), base, 4, 5, false).getLong(56));
        assertEquals(0, encode(other.snapshot(), base, 4, 6, true).getLong(56));
        var old = other.snapshot();
        try (var update = other.begin(1)) { update.setInt(0, 5); update.commit(); }
        encode(other.snapshot(), base, 6, 7, true);
        assertEquals(0, encode(old, base, 7, 8, true).getLong(56));
    }

    @Test
    void surfaceMetadataIsCompleteInFullAndDeltaWithoutReplacingTypedProps() {
        var source = store(32);
        var base = new InputBase();
        var props = source.snapshot();
        var a = Map.<String, Object>of("revision", 9007199254740993L, "entries", java.util.List.of());
        var b = Map.<String, Object>of("revision", 9007199254740994L, "entries", java.util.List.of());
        var first = encode(props, base, 0, 1, true, a);
        assertEquals(TYPED_SURFACE_CONTEXT_SCHEMA, first.getShort(6));
        assertEquals(RECORD, first.get(props.packetBytes()));
        assertEquals(0, first.getLong(56));
        var delta = encode(props, base, 1, 2, true, b);
        assertEquals(TYPED_SURFACE_CONTEXT_SCHEMA, delta.getShort(6));
        assertEquals(1, delta.getLong(56));
        assertEquals(0, delta.getInt(96));
        assertEquals(RECORD, delta.get(100));
        assertEquals(first.limit() - props.packetBytes(), delta.limit() - 100);
        assertEquals(TYPED_CONTEXT_SCHEMA, encode(props, base, 2, 3, true).getShort(6));
        assertEquals(SURFACE_CONTEXT_SCHEMA, encode(Map.of("ordinary", 1), base, 3, 4, true, a).getShort(6));
        var large = Map.<String, Object>of("revision", 3L, "entries", java.util.List.of("x".repeat(MAX_RETAINED_INPUT_BYTES)));
        assertEquals(SURFACE_CONTEXT_SCHEMA, encode(props, base, 4, 5, true, large).getShort(6));
        assertEquals(0, encode(props, base, 5, 6, true, a).getLong(56));
    }

    @Test
    void sparseSchemaUsesWireOrdinalsNotSchemaIds() {
        var source = store(8);
        try (var update = source.begin(1)) { update.remove(0); update.remove(3); update.commit(); }
        var base = new InputBase();
        encode(source.snapshot(), base, 0, 1, true);
        try (var update = source.begin(2)) { update.setInt(4, 4444); update.commit(); }
        var delta = encode(source.snapshot(), base, 1, 2, true);
        assertEquals(1, delta.getLong(56));
        assertEquals(1, delta.getInt(96));
        assertEquals(2, delta.getInt(100));
        assertEquals(4444, delta.getInt(105));
    }

    @Test
    void legacyAndOversizedInputsDoNotEstablishRetainedBase() {
        var base = new InputBase();
        var source = store(8);
        encode(source.snapshot(), base, 0, 1, true);
        assertEquals(CONTEXT_SCHEMA, encode(Map.of("legacy", 1), base, 1, 2, true).getShort(6));
        assertEquals(0, encode(source.snapshot(), base, 2, 3, true).getLong(56));
        var large = new UiScriptDataStore(new UiScriptDataStore.Schema(new UiScriptDataStore.Field("data", VALUE)));
        try (var update = large.begin(0)) { update.setValue(0, "x".repeat(MAX_RETAINED_INPUT_BYTES)); update.commit(); }
        assertEquals(CONTEXT_SCHEMA, encode(large.snapshot(), base, 3, 4, true).getShort(6));
        assertEquals(CONTEXT_SCHEMA, encode(large.snapshot(), base, 4, 5, true).getShort(6));
        assertEquals(0, encode(source.snapshot(), base, 5, 6, true).getLong(56));
    }
}
