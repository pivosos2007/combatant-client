/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptPacket.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.DEFINE_NODE;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.INSTANTIATE_NODE;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.REUSE_SLOT;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.REUSE_SUBTREE;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptResultPacket.REUSE_CHILD_RUN;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptResultPacketTest {
    private final List<UiScriptResultPacket.Templates> retained = new ArrayList<>();

    private UiScriptResultPacket.Templates templates() {
        var state = new UiScriptResultPacket.Templates();
        retained.add(state);
        return state;
    }

    @AfterEach
    void releaseNativeStores() {
        for (var state : retained) state.close();
    }

    private static ByteBuffer packet(int ops) { return packet(ops, 0, 11); }

    private static ByteBuffer packet(int ops, long base, long revision) {
        ByteBuffer b = ByteBuffer.allocateDirect(4096).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) VERSION).putShort((short) UiScriptResultPacket.RESULT_SCHEMA);
        b.putInt(0).putInt(ops).putLong(9007199254740993L).putLong(7).putLong(base).putLong(revision);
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

    private static void finish(ByteBuffer b) {
        int size = b.position();
        b.putInt(8, size).putInt(52, size - HEADER_BYTES).position(0);
    }

    private static UiScriptRenderResult read(UiScriptResultPacket reader, ByteBuffer b,
                                             UiScriptResultPacket.Templates templates, long revision, boolean tracked) {
        return reader.read(b, 9007199254740993L, 7, templates.revision(), revision, templates, tracked);
    }

    private static void definition(ByteBuffer b, int id, int handle, int... fields) {
        b.put((byte) DEFINE_NODE).putInt(id).putInt(handle).putInt(fields.length);
        for (int field : fields) b.put((byte) field);
    }

    private static void instantiate(ByteBuffer b, int id, int handle) {
        b.put((byte) INSTANTIATE_NODE).putInt(id).putInt(handle);
    }

    @Test
    void lowersNativeTreeAndDependenciesWithoutRetainingInputStorage() {
        ByteBuffer b = packet(2);
        b.put((byte) DEFINE_NODE).putInt(1).putInt(1).putInt(4);
        b.put((byte) 1).put((byte) 0); string(b, "id");
        b.put((byte) 9).put((byte) 6);
        text(b, "panel");
        b.put((byte) BIGINT); string(b, "18446744073709551615");
        b.put((byte) ARRAY).putInt(3);
        b.put((byte) NULL);
        b.put((byte) ARRAY).putInt(2); text(b, "Кириллица"); b.put((byte) FALSE);
        b.put((byte) DEFINE_NODE).putInt(2).putInt(2).putInt(2);
        b.put((byte) 1).put((byte) 0); string(b, "text");
        text(b, "text"); text(b, "leaf");
        b.put((byte) RECORD).putInt(2);
        string(b, "nullable"); b.put((byte) NULL);
        string(b, "undefined"); b.put((byte) UNDEFINED);
        b.put((byte) ARRAY).putInt(1); b.put((byte) ARRAY).putInt(2);
        text(b, "value"); b.put((byte) ARRAY).putInt(2); text(b, "props"); text(b, "id");
        finish(b);
        var reader = new UiScriptResultPacket();
        var templates = templates();
        var result = read(reader, b, templates, 11, true);
        assertTrue(result.success());
        assertEquals(new BigInteger("18446744073709551615"), result.root().props().get("id"));
        assertTrue(result.root().props().containsKey("nullable"));
        assertTrue(result.root().props().containsKey("undefined"));
        assertFalse(result.root().props().containsKey("missing"));
        assertEquals(2, result.root().children().size());
        assertEquals("leaf", result.root().children().get(1).props().string("text", ""));
        assertEquals(List.of(new UiScriptDependencies.Dependency("value", List.of("props", "id"))), result.dependencies());
        // A later packet can reuse the reader and overwrite the old native storage.
        b.position(HEADER_BYTES);
        b.put((byte) ARRAY).putInt(0);
        b.putInt(12, 1).putLong(32, 11).putLong(40, 12);
        finish(b);
        assertTrue(read(reader, b, templates, 12, false).root().children().isEmpty());
        assertEquals("leaf", result.root().children().get(1).props().string("text", ""));
    }

    @Test
    void rejectsWrongIdentityBoundsDuplicateFieldsAndRecovers() {
        var reader = new UiScriptResultPacket();
        var templates = templates();
        ByteBuffer b = packet(1);
        definition(b, 1, 1, 2, 2);
        text(b, "one"); text(b, "two");
        finish(b);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, b, templates, 11, false));
        b.position(HEADER_BYTES); b.put((byte) ARRAY).putInt(0); finish(b);
        b.putLong(40, 12);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, b, templates, 11, false));
        b.putLong(40, 11);
        int size = b.getInt(8);
        b.putInt(8, size + 1).putInt(52, size + 1 - HEADER_BYTES);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, b, templates, 11, false));
        b.putInt(8, size).putInt(52, size - HEADER_BYTES);
        assertTrue(read(reader, b, templates, 11, false).success());
    }

    @Test
    void retainsTemplatesAcrossResultsAndRollsBackInvalidDefinitions() {
        var reader = new UiScriptResultPacket();
        var templates = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 9); text(first, "panel");
        first.put((byte) ARRAY).putInt(2);
        definition(first, 2, 2, 1, 2); text(first, "text"); text(first, "first");
        instantiate(first, 2, 3); text(first, "text"); text(first, "second");
        finish(first);
        var initial = read(reader, first, templates, 11, false);
        assertEquals(2, initial.root().children().size());
        assertEquals(2, templates.size());
        assertEquals(11, templates.revision());

        var second = packet(1, 11, 12);
        instantiate(second, 2, 4); text(second, "text"); text(second, "changed");
        finish(second);
        assertTrue(read(reader, second, templates, 12, false).success());
        assertEquals(2, templates.size());
        assertEquals(12, templates.revision());

        var invalid = packet(1, 12, 13);
        definition(invalid, 3, 5, 1); text(invalid, "panel");
        invalid.put((byte) NULL); // trailing data after a staged descriptor
        finish(invalid);
        assertThrows(UiScriptResultPacket.DecodeFailure.class,
                () -> read(reader, invalid, templates, 13, false));
        assertEquals(12, templates.revision());
        assertEquals(2, templates.size());
        var unknown = packet(1, 12, 14);
        instantiate(unknown, 3, 5); text(unknown, "panel"); finish(unknown);
        assertThrows(UiScriptResultPacket.DecodeFailure.class,
                () -> read(reader, unknown, templates, 14, false));

        // The sender observed an unacknowledged result and starts a fresh dictionary.
        var reset = packet(1, 0, 15);
        definition(reset, 1, 1, 1); text(reset, "panel"); finish(reset);
        assertTrue(read(reader, reset, templates, 15, false).success());
        assertEquals(1, templates.size());
        var transientShape = packet(1, 15, 16);
        definition(transientShape, 0, 2, 1, 2); text(transientShape, "text"); text(transientShape, "ephemeral");
        finish(transientShape);
        assertTrue(read(reader, transientShape, templates, 16, false).success());
        assertEquals(1, templates.size());
        var wrongBase = packet(1, 12, 17);
        instantiate(wrongBase, 1, 2); text(wrongBase, "panel"); finish(wrongBase);
        assertThrows(UiScriptResultPacket.DecodeFailure.class,
                () -> read(reader, wrongBase, templates, 17, false));
        var wrongFieldCode = packet(1, 16, 18);
        definition(wrongFieldCode, 2, 2, 255); text(wrongFieldCode, "panel"); finish(wrongFieldCode);
        assertThrows(UiScriptResultPacket.DecodeFailure.class,
                () -> read(reader, wrongFieldCode, templates, 18, false));
        assertEquals(16, templates.revision());
        assertEquals(1, templates.size());
    }

    @Test
    void retainsScalarSlotsWithoutBorrowingPacketStorageAndRollsBackRejectedUpdates() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        ByteBuffer b = packet(1);
        b.put((byte) DEFINE_NODE).putInt(1).putInt(1).putInt(4).put((byte) 1);
        b.put((byte) 0); string(b, "text");
        b.put((byte) 0); string(b, "identity");
        b.put((byte) 0); string(b, "marker");
        text(b, "text"); text(b, "old");
        b.put((byte) BIGINT); string(b, "18446744073709551615");
        b.put((byte) F64).putDouble(-0.0d);
        finish(b);
        var initial = read(reader, b, state, 11, false);
        int firstBytes = state.slotBytes();
        assertTrue(firstBytes > 0);
        // Overwrite the complete V8-equivalent result allocation. The retained values are owned by Java.
        for (int i = HEADER_BYTES; i < b.capacity(); i++) b.put(i, (byte) 0x7f);
        b.position(HEADER_BYTES).putLong(32, 11).putLong(40, 12);
        instantiate(b, 1, 1); b.put((byte) REUSE_SLOT); text(b, "new");
        b.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT); finish(b);
        var changed = read(reader, b, state, 12, false);
        assertEquals("new", changed.root().props().get("text"));
        assertEquals(new BigInteger("18446744073709551615"), changed.root().props().get("identity"));
        assertEquals(Double.doubleToRawLongBits(-0d), Double.doubleToRawLongBits((Double) changed.root().props().get("marker")));
        assertEquals("old", initial.root().props().get("text"));
        assertEquals(firstBytes, state.slotBytes()); // equal-length replacement

        var invalid = packet(1, 12, 13);
        instantiate(invalid, 1, 1); invalid.put((byte) REUSE_SLOT); text(invalid, "rejected");
        invalid.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT).put((byte) NULL); finish(invalid);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, invalid, state, 13, false));
        assertEquals(12, state.revision());
        assertEquals(firstBytes, state.slotBytes());
        var keep = packet(1, 12, 14);
        instantiate(keep, 1, 1);
        for (int i = 0; i < 4; i++) keep.put((byte) REUSE_SLOT);
        finish(keep);
        assertEquals("new", read(reader, keep, state, 14, false).root().props().get("text"));
        state.clear();
        assertEquals(0, state.slotBytes());
        assertEquals(0, state.revision());
    }

    @Test
    void rejectsReuseWithoutMatchingBaseHandleTemplateOrCacheableValue() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 2); text(first, "text"); first.put((byte) NULL); finish(first);
        assertTrue(read(reader, first, state, 11, false).success());
        var missing = packet(1, 11, 12);
        instantiate(missing, 1, 1); missing.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT); finish(missing);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, missing, state, 12, false));
        var wrongShape = packet(1, 11, 13);
        definition(wrongShape, 2, 1, 1); wrongShape.put((byte) REUSE_SLOT); finish(wrongShape);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, wrongShape, state, 13, false));
        var reset = packet(1, 0, 14);
        definition(reset, 1, 1, 1, 2); reset.put((byte) REUSE_SLOT); text(reset, "key"); finish(reset);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, reset, state, 14, false));
        var transientShape = packet(1, 11, 15);
        definition(transientShape, 0, 2, 1, 2); transientShape.put((byte) REUSE_SLOT); text(transientShape, "key"); finish(transientShape);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, transientShape, state, 15, false));
        var badChild = packet(1, 11, 16);
        definition(badChild, 2, 1, 1, 9); text(badChild, "panel"); badChild.put((byte) REUSE_SLOT); finish(badChild);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, badChild, state, 16, false));
        assertEquals(11, state.revision());
        assertEquals(1, state.size());
        var recovered = packet(1, 0, 17);
        definition(recovered, 1, 1, 1, 2); text(recovered, "text"); text(recovered, "fresh"); finish(recovered);
        assertTrue(read(reader, recovered, state, 17, false).success());
    }

    @Test
    void nativeSlotRetentionHasBoundedBudgetAndReleasesOnClose() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        ByteBuffer b = ByteBuffer.allocateDirect(1024 * 1024).order(ByteOrder.LITTLE_ENDIAN);
        b.put(packet(1).limit(HEADER_BYTES).position(0));
        int count = 1000;
        b.put((byte) ARRAY).putInt(count);
        for (int i = 0; i < count; i++) {
            if (i == 0) {
                b.put((byte) DEFINE_NODE).putInt(1).putInt(1).putInt(2).put((byte) 1).put((byte) 0);
                string(b, "text");
            } else instantiate(b, 1, i + 1);
            text(b, "text"); text(b, "x".repeat(400));
        }
        finish(b);
        assertEquals(count, read(reader, b, state, 11, false).root().children().size());
        assertTrue(state.slotBytes() > UiScriptResultPacket.SLOT_BUDGET - 1024);
        assertTrue(state.slotBytes() <= UiScriptResultPacket.SLOT_BUDGET);
        state.close();
        assertEquals(0, state.slotBytes());
    }

    @Test
    void keyedHandlesFollowSiblingReordersAndRetiredHandlesCannotReturn() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        first.put((byte) ARRAY).putInt(2);
        definition(first, 1, 1, 1, 2, 0); // type, key, literal text
        // The helper emits the literal code but not the following name.
        string(first, "text");
        text(first, "text"); text(first, "a"); text(first, "A");
        instantiate(first, 1, 2); text(first, "text"); text(first, "b"); text(first, "B");
        finish(first);
        assertEquals(2, read(reader, first, state, 11, false).root().children().size());
        assertEquals(2, state.handleCount());

        var reordered = packet(1, 11, 12);
        reordered.put((byte) ARRAY).putInt(2);
        for (int handle : new int[]{2, 1}) {
            instantiate(reordered, 1, handle);
            for (int i = 0; i < 3; i++) reordered.put((byte) REUSE_SLOT);
        }
        finish(reordered);
        var children = read(reader, reordered, state, 12, false).root().children();
        assertEquals("B", children.get(0).props().get("text"));
        assertEquals("A", children.get(1).props().get("text"));

        var wrongKey = packet(1, 12, 13);
        instantiate(wrongKey, 1, 2); text(wrongKey, "text"); text(wrongKey, "different"); text(wrongKey, "B");
        finish(wrongKey);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, wrongKey, state, 13, false));
        assertEquals(12, state.revision());
        assertEquals(2, state.handleCount());

        var duplicate = packet(1, 12, 14);
        duplicate.put((byte) ARRAY).putInt(2);
        for (int i = 0; i < 2; i++) {
            instantiate(duplicate, 1, 2);
            for (int f = 0; f < 3; f++) duplicate.put((byte) REUSE_SLOT);
        }
        finish(duplicate);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, duplicate, state, 14, false));

        var removed = packet(1, 12, 15);
        instantiate(removed, 1, 2);
        for (int i = 0; i < 3; i++) removed.put((byte) REUSE_SLOT);
        finish(removed);
        assertEquals("B", read(reader, removed, state, 15, false).root().props().get("text"));
        assertEquals(1, state.handleCount());
        var retired = packet(1, 15, 16);
        instantiate(retired, 1, 1); text(retired, "text"); text(retired, "a"); text(retired, "A"); finish(retired);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, retired, state, 16, false));
        var fresh = packet(1, 15, 17);
        instantiate(fresh, 1, 3); text(fresh, "text"); text(fresh, "a"); text(fresh, "A"); finish(fresh);
        assertEquals("A", read(reader, fresh, state, 17, false).root().props().get("text"));
    }

    @Test
    void validatesParentScopeAndDisallowsRetentionUnderEphemeralParents() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 2, 9); text(first, "panel"); text(first, "parent");
        definition(first, 2, 2, 1, 2); text(first, "text"); text(first, "child"); finish(first);
        assertTrue(read(reader, first, state, 11, false).success());
        var wrongParent = packet(1, 11, 12);
        instantiate(wrongParent, 2, 2); text(wrongParent, "text"); text(wrongParent, "child"); finish(wrongParent);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, wrongParent, state, 12, false));
        var ephemeralParent = packet(1, 11, 13);
        instantiate(ephemeralParent, 1, 0); text(ephemeralParent, "panel"); text(ephemeralParent, "parent");
        instantiate(ephemeralParent, 2, 3); text(ephemeralParent, "text"); text(ephemeralParent, "child"); finish(ephemeralParent);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, ephemeralParent, state, 13, false));
        assertEquals(11, state.revision());
    }

    @Test
    void nativeTopologyPublishesOrderedRetainedChildrenAndRollsBackTogether() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 9); text(first, "panel");
        first.put((byte) ARRAY).putInt(4);
        definition(first, 2, 2, 1, 2); text(first, "text"); text(first, "ключ-α");
        text(first, "literal");
        instantiate(first, 2, 0); text(first, "text"); text(first, "ephemeral");
        instantiate(first, 2, 3); text(first, "text"); text(first, "ключ-β");
        finish(first);
        assertEquals(4, read(reader, first, state, 11, false).root().children().size());
        assertEquals(3, state.handleCount());
        assertEquals(1, state.firstRetainedChild(0));
        assertEquals(0, state.nextRetainedSibling(1));
        assertEquals(2, state.firstRetainedChild(1));
        assertEquals(3, state.nextRetainedSibling(2));
        assertEquals(0, state.nextRetainedSibling(3));
        assertEquals(1, state.retainedParent(3));
        // Ordinals count authored object nodes, including unretained ones, not literals.
        assertEquals(3, state.retainedOrdinal(3));
        assertEquals(2, state.retainedTemplate(3));

        var reordered = packet(1, 11, 12);
        instantiate(reordered, 1, 1); reordered.put((byte) REUSE_SLOT);
        reordered.put((byte) ARRAY).putInt(2);
        for (int handle : new int[]{3, 2}) {
            instantiate(reordered, 2, handle);
            reordered.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
        }
        finish(reordered);
        assertTrue(read(reader, reordered, state, 12, false).success());
        assertEquals(3, state.firstRetainedChild(1));
        assertEquals(2, state.nextRetainedSibling(3));
        assertEquals(0, state.nextRetainedSibling(2));
        assertEquals(1, state.retainedOrdinal(3));
        assertEquals(2, state.retainedOrdinal(2));
        int bytes = state.subtreeBytes();

        var invalid = packet(1, 12, 13);
        instantiate(invalid, 1, 1); invalid.put((byte) REUSE_SLOT);
        instantiate(invalid, 2, 2); text(invalid, "text"); text(invalid, "ключ-β");
        finish(invalid);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, invalid, state, 13, false));
        assertEquals(12, state.revision());
        assertEquals(3, state.firstRetainedChild(1));
        assertEquals(2, state.nextRetainedSibling(3));
        assertEquals(bytes, state.subtreeBytes());

        var replay = packet(1, 12, 14);
        reuseSubtree(replay, 1); finish(replay);
        assertEquals("ключ-β", read(reader, replay, state, 14, false).root().children().getFirst().key());
        assertEquals(3, state.firstRetainedChild(1));
        assertEquals(2, state.nextRetainedSibling(3));

        var empty = packet(1, 14, 15);
        empty.put((byte) ARRAY).putInt(0); finish(empty);
        assertTrue(read(reader, empty, state, 15, false).success());
        assertEquals(0, state.handleCount());
        assertEquals(0, state.firstRetainedChild(0));
        assertEquals(0, state.subtreeBytes());
    }

    @Test
    void nativeTopologyGrowsReindexesSparseHandlesAndClosesBothBanks() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        final int count = 300;
        ByteBuffer first = ByteBuffer.allocateDirect(128 * 1024).order(ByteOrder.LITTLE_ENDIAN);
        first.put(packet(1).limit(HEADER_BYTES).position(0));
        // Force graph and key arena growth while the parent is reserved but not yet validated.
        definition(first, 1, 1, 1, 9, 2); text(first, "panel");
        first.put((byte) ARRAY).putInt(count);
        for (int i = 2; i <= count + 1; i++) {
            if (i == 2) definition(first, 2, i, 1, 2);
            else instantiate(first, 2, i);
            text(first, "text"); text(first, "ключ-" + i + "-" + "界".repeat(32));
        }
        text(first, "parent-界");
        finish(first);
        assertEquals(count, read(reader, first, state, 11, false).root().children().size());
        assertEquals(count + 1, state.handleCount());
        assertEquals(1, state.firstRetainedChild(0));
        assertEquals(2, state.firstRetainedChild(1));
        for (int i = 2; i <= count + 1; i++) {
            assertEquals(i == count + 1 ? 0 : i + 1, state.nextRetainedSibling(i));
            assertEquals(i - 1, state.retainedOrdinal(i));
            assertEquals(1, state.retainedParent(i));
        }
        assertTrue(state.graphCapacityBytes() > 4096);

        var sparse = packet(1, 11, 12);
        instantiate(sparse, 1, 1); sparse.put((byte) REUSE_SLOT);
        sparse.put((byte) ARRAY).putInt(2);
        instantiate(sparse, 2, count + 1); sparse.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
        instantiate(sparse, 2, count + 2); text(sparse, "text"); text(sparse, "new");
        sparse.put((byte) REUSE_SLOT);
        finish(sparse);
        assertEquals("parent-界", read(reader, sparse, state, 12, false).root().key());
        assertEquals(3, state.handleCount());
        assertEquals(1, state.firstRetainedChild(0));
        assertEquals(count + 1, state.firstRetainedChild(1));
        assertEquals(count + 2, state.nextRetainedSibling(count + 1));
        assertEquals(0, state.nextRetainedSibling(count + 2));
        assertEquals(1, state.retainedOrdinal(count + 1));
        assertThrows(IllegalStateException.class, () -> state.retainedParent(2));
        assertTrue(state.graphCapacityBytes() <= 2L * (UiScriptResultPacket.MAX_NODE_HANDLES * 48L
                + UiScriptResultPacket.NODE_HANDLE_BUDGET));
        state.close();
        assertEquals(0, state.handleCount());
        assertEquals(0, state.firstRetainedChild(0));
        assertEquals(0L, state.graphCapacityBytes());
    }

    private static void childRun(ByteBuffer b, int firstHandle, int signedCount) {
        b.put((byte) REUSE_CHILD_RUN).putInt(firstHandle).putInt(signedCount);
    }

    @Test
    void childRunsReplayAcrossRevisionsAndComposeWithInsertionsAndRemovals() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        final int count = 32;
        var first = packet(1);
        definition(first, 1, 1, 1, 9); text(first, "panel");
        first.put((byte) ARRAY).putInt(count);
        for (int i = 2; i < count + 2; i++) {
            if (i == 2) definition(first, 2, i, 1, 2);
            else instantiate(first, 2, i);
            text(first, "text"); text(first, "n" + i);
        }
        finish(first);
        assertTrue(read(reader, first, state, 11, false).success());

        var warm = packet(1, 11, 12);
        instantiate(warm, 1, 1); warm.put((byte) REUSE_SLOT);
        warm.put((byte) ARRAY).putInt(count);
        for (int i = 2; i < count + 2; i++) {
            instantiate(warm, 2, i); warm.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
        }
        finish(warm);
        read(reader, warm, state, 12, false);

        var compressed = packet(1, 12, 13);
        instantiate(compressed, 1, 1); compressed.put((byte) REUSE_SLOT);
        compressed.put((byte) ARRAY).putInt(count);
        childRun(compressed, 2, count); finish(compressed);
        // Logical child count exceeds remaining payload bytes. Must still decode all children.
        var root = read(reader, compressed, state, 13, false).root();
        assertEquals(count, root.children().size());
        assertEquals("n2", root.children().getFirst().key());
        assertEquals("n33", root.children().getLast().key());

        var replay = packet(1, 13, 14);
        reuseSubtree(replay, 1); finish(replay);
        assertEquals(count, read(reader, replay, state, 14, false).root().children().size());
        assertEquals(1, state.retainedParent(33));

        // Drop 2..30, reverse 33..31, insert a literal and a new keyed child.
        var changed = packet(1, 14, 15);
        instantiate(changed, 1, 1); changed.put((byte) REUSE_SLOT);
        changed.put((byte) ARRAY).putInt(5);
        childRun(changed, 33, -3);
        text(changed, "literal");
        instantiate(changed, 2, 34); text(changed, "text"); text(changed, "new");
        finish(changed);
        var children = read(reader, changed, state, 15, false).root().children();
        assertEquals(List.of("n33", "n32", "n31", "", "new"), children.stream().map(n -> n.key()).toList());
        assertEquals(5, state.handleCount());
        assertEquals(33, state.firstRetainedChild(1));
        assertEquals(32, state.nextRetainedSibling(33));
        assertEquals(31, state.nextRetainedSibling(32));
        assertEquals(34, state.nextRetainedSibling(31));
        assertEquals(0, state.nextRetainedSibling(34));
        assertEquals(4, state.retainedOrdinal(34));
    }

    @Test
    void malformedChildRunsCannotPublishPartialTopology() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 9); text(first, "panel");
        first.put((byte) ARRAY).putInt(2);
        definition(first, 2, 2, 1, 2); text(first, "text"); text(first, "a");
        instantiate(first, 2, 3); text(first, "text"); text(first, "b");
        finish(first); read(reader, first, state, 11, false);
        var warm = packet(1, 11, 12);
        instantiate(warm, 1, 1); warm.put((byte) REUSE_SLOT);
        warm.put((byte) ARRAY).putInt(2);
        for (int handle : new int[]{2, 3}) {
            instantiate(warm, 2, handle); warm.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT);
        }
        finish(warm); read(reader, warm, state, 12, false);
        int bytes = state.subtreeBytes();

        for (int[] range : new int[][]{{2, 0}, {2, 1}, {2, -1}, {2, 3}, {2, Integer.MIN_VALUE},
                {Integer.MAX_VALUE, 2}, {1, -2}, {0, 2}, {3, 2}, {1, 2}}) {
            var bad = packet(1, 12, 13);
            instantiate(bad, 1, 1); bad.put((byte) REUSE_SLOT);
            bad.put((byte) ARRAY).putInt(2); childRun(bad, range[0], range[1]); finish(bad);
            assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, bad, state, 13, false));
            assertEquals(12, state.revision());
            assertEquals(2, state.firstRetainedChild(1));
            assertEquals(3, state.nextRetainedSibling(2));
            assertEquals(bytes, state.subtreeBytes());
        }
        var duplicate = packet(1, 12, 13);
        instantiate(duplicate, 1, 1); duplicate.put((byte) REUSE_SLOT);
        duplicate.put((byte) ARRAY).putInt(3);
        childRun(duplicate, 2, 2); reuseSubtree(duplicate, 2); finish(duplicate);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, duplicate, state, 13, false));

        var wrongParent = packet(1, 12, 13);
        wrongParent.put((byte) ARRAY).putInt(2); childRun(wrongParent, 2, 2); finish(wrongParent);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, wrongParent, state, 13, false));
        var unscoped = packet(1, 12, 13);
        childRun(unscoped, 2, 2); finish(unscoped);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, unscoped, state, 13, false));
        var reset = packet(1, 0, 13);
        reset.put((byte) ARRAY).putInt(2); childRun(reset, 2, 2); finish(reset);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, reset, state, 13, false));
        var truncated = packet(1, 12, 13);
        instantiate(truncated, 1, 1); truncated.put((byte) REUSE_SLOT);
        truncated.put((byte) ARRAY).putInt(2).put((byte) REUSE_CHILD_RUN).putInt(2); finish(truncated);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, truncated, state, 13, false));
        var valueArray = packet(1, 12, 13);
        definition(valueArray, 3, 1, 1, 6); text(valueArray, "panel");
        valueArray.put((byte) RECORD).putInt(1); string(valueArray, "data");
        valueArray.put((byte) ARRAY).putInt(2); childRun(valueArray, 2, 2); finish(valueArray);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, valueArray, state, 13, false));
        assertEquals(12, state.revision());
        assertEquals(2, state.firstRetainedChild(1));
        assertEquals(bytes, state.subtreeBytes());

        var recovery = packet(1, 12, 14);
        instantiate(recovery, 1, 1); recovery.put((byte) REUSE_SLOT);
        recovery.put((byte) ARRAY).putInt(2); childRun(recovery, 3, -2); finish(recovery);
        assertEquals("b", read(reader, recovery, state, 14, false).root().children().getFirst().key());
        assertEquals(3, state.firstRetainedChild(1));
        assertEquals(2, state.nextRetainedSibling(3));
    }

    private static void reuseSubtree(ByteBuffer b, int handle) {
        b.put((byte) REUSE_SUBTREE).putInt(handle);
    }

    @Test
    void replaysNestedSubtreesAndScalarSlotsFromAcknowledgedNativeBanks() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 9); text(first, "panel");
        definition(first, 2, 2, 1, 2); text(first, "text"); text(first, "child"); finish(first);
        assertTrue(read(reader, first, state, 11, false).success());
        assertEquals(0, state.subtreeBytes()); // no definitions may be retained for replay

        var warm = packet(1, 11, 12);
        instantiate(warm, 1, 1); warm.put((byte) REUSE_SLOT);
        instantiate(warm, 2, 2); warm.put((byte) REUSE_SLOT).put((byte) REUSE_SLOT); finish(warm);
        assertTrue(read(reader, warm, state, 12, false).success());
        assertTrue(state.subtreeBytes() > 0);
        for (int i = HEADER_BYTES; i < warm.capacity(); i++) warm.put(i, (byte) 0x7f);

        var nested = packet(1, 12, 13);
        instantiate(nested, 1, 1); nested.put((byte) REUSE_SLOT); reuseSubtree(nested, 2); finish(nested);
        assertTrue(read(reader, nested, state, 13, false).success());
        int retainedBytes = state.subtreeBytes();
        var root = packet(2, 13, 14);
        reuseSubtree(root, 1); root.put((byte) ARRAY).putInt(0); finish(root);
        var result = read(reader, root, state, 14, true);
        assertEquals("child", result.root().children().getFirst().key());
        assertEquals(List.of(), result.dependencies());
        assertEquals(retainedBytes, state.subtreeBytes());
        assertEquals(2, state.handleCount());

        var invalid = packet(1, 14, 15);
        reuseSubtree(invalid, 1); invalid.put((byte) NULL); finish(invalid);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, invalid, state, 15, false));
        assertEquals(14, state.revision());
        assertEquals(retainedBytes, state.subtreeBytes());
        var wrongScope = packet(1, 14, 16);
        reuseSubtree(wrongScope, 2); finish(wrongScope);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, wrongScope, state, 16, false));
        var reset = packet(1, 0, 17);
        reuseSubtree(reset, 1); finish(reset);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, reset, state, 17, false));
        var recovery = packet(1, 14, 18);
        reuseSubtree(recovery, 1); finish(recovery);
        assertEquals("child", read(reader, recovery, state, 18, false).root().children().getFirst().key());
        // A changed descendant is sent explicitly; its old reference must not leak into
        // a subsequently retained ancestor. Keep the same key and change another field.
        var changed = packet(1, 18, 19);
        instantiate(changed, 1, 1); changed.put((byte) REUSE_SLOT);
        definition(changed, 3, 2, 1, 2, 0); string(changed, "text");
        text(changed, "text"); text(changed, "child"); text(changed, "updated"); finish(changed);
        assertEquals("updated", read(reader, changed, state, 19, false).root().children().getFirst().props().get("text"));
        assertEquals(0, state.subtreeBytes()); // changed template must not be replayed as a definition
        var oldReference = packet(1, 19, 20);
        reuseSubtree(oldReference, 1); finish(oldReference);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, oldReference, state, 20, false));
        var newWarm = packet(1, 19, 21);
        instantiate(newWarm, 1, 1); newWarm.put((byte) REUSE_SLOT);
        instantiate(newWarm, 3, 2);
        for (int i = 0; i < 3; i++) newWarm.put((byte) REUSE_SLOT);
        finish(newWarm);
        assertTrue(read(reader, newWarm, state, 21, false).success());
        var newReference = packet(1, 21, 22);
        reuseSubtree(newReference, 1); finish(newReference);
        assertEquals("updated", read(reader, newReference, state, 22, false).root().children().getFirst().props().get("text"));
        var removed = packet(1, 22, 23);
        removed.put((byte) ARRAY).putInt(0); finish(removed);
        assertTrue(read(reader, removed, state, 23, false).success());
        assertEquals(0, state.subtreeBytes());
        var retired = packet(1, 23, 24);
        reuseSubtree(retired, 1); finish(retired);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, retired, state, 24, false));
    }

    @Test
    void retainedSubtreeRejectsDuplicateHandlesAndBoundsNativeRetention() {
        var reader = new UiScriptResultPacket();
        var state = templates();
        var first = packet(1);
        definition(first, 1, 1, 1, 2); text(first, "text"); text(first, "a"); finish(first);
        read(reader, first, state, 11, false);
        var warm = packet(1, 11, 12);
        instantiate(warm, 1, 1); text(warm, "text"); text(warm, "a"); finish(warm);
        read(reader, warm, state, 12, false);
        var duplicate = packet(1, 12, 13);
        duplicate.put((byte) ARRAY).putInt(2); reuseSubtree(duplicate, 1); reuseSubtree(duplicate, 1); finish(duplicate);
        assertThrows(UiScriptResultPacket.DecodeFailure.class, () -> read(reader, duplicate, state, 13, false));
        assertEquals(12, state.revision());

        ByteBuffer b = ByteBuffer.allocateDirect(1024 * 1024).order(ByteOrder.LITTLE_ENDIAN);
        b.put(packet(1, 0, 14).limit(HEADER_BYTES).position(0));
        b.put((byte) ARRAY).putInt(100);
        for (int i = 0; i < 100; i++) {
            if (i == 0) { definition(b, 1, 1, 1, 0); string(b, "text"); }
            else instantiate(b, 1, i + 1);
            text(b, "text"); text(b, "x".repeat(3000));
        }
        finish(b);
        assertEquals(100, read(reader, b, state, 14, false).root().children().size());
        assertTrue(state.subtreeBytes() > UiScriptResultPacket.SUBTREE_BUDGET - 7000);
        assertTrue(state.subtreeBytes() <= UiScriptResultPacket.SUBTREE_BUDGET);
        state.close();
        assertEquals(0, state.subtreeBytes());
    }

    @Test
    void contextHeaderAcknowledgesOnlyEarlierResult() {
        var request = new UiScriptPacket();
        assertThrows(IllegalArgumentException.class, () -> request.prepare(null, 1, 2, 4, 4));
        request.prepare(null, 1, 2, 3, 4);
        try {
            var bytes = ByteBuffer.allocateDirect(request.size()).order(ByteOrder.LITTLE_ENDIAN);
            request.write(bytes);
            assertEquals(UiScriptPacket.CONTEXT_SCHEMA, bytes.getShort(6));
            assertEquals(3L, bytes.getLong(32));
            assertEquals(4L, bytes.getLong(40));
        } finally { request.clear(); }
    }

    @Test
    void actualRenderModesReuseNativeBackingAndPreserveBigInt() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/native_result.js");
        var source = """
                const OriginalDataView = DataView;
                OriginalDataView.prototype.setUint32 = function() { throw new Error('uncaptured write'); };
                globalThis.ArrayBuffer = function() { throw new Error('exposed buffer'); };
                export function render(ctx) {
                  if (ctx.props.fail) { const cyclic = {}; cyclic.children = cyclic; return cyclic; }
                  if (ctx.props.badType) return {type:'not-a-real-ui-node', extraField:1};
                  return {type:'panel', children:[{type:'text', text:ctx.props.text}],
                    props:{identity:18446744073709551615n, marker:-0}};
                }
                """;
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var props = new combatant.client.render.engine.renderer.ui.runtime.core.UiProps(Map.of("text", "я".repeat(5000), "fail", false));
            var context = new UiScriptRenderContext(1, 0, 0, 120, 45, props);
            var first = instance.render(module, context);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            assertEquals(new BigInteger("18446744073709551615"), first.root().props().get("identity"));
            assertEquals(Double.doubleToRawLongBits(-0d), Double.doubleToRawLongBits((Double) first.root().props().get("marker")));
            int references = engine.referenceCount();
            var next = instance.renderTracked(module, context);
            assertTrue(next.success(), () -> String.valueOf(next.error()));
            assertEquals(references, engine.referenceCount());
            assertFalse(instance.render(module, new UiScriptRenderContext(2, 0, 0, 120, 45,
                    new combatant.client.render.engine.renderer.ui.runtime.core.UiProps(Map.of("fail", true)))).success());
            assertTrue(instance.render(module, context).success());
            assertFalse(instance.render(module, new UiScriptRenderContext(3, 0, 0, 120, 45,
                    new combatant.client.render.engine.renderer.ui.runtime.core.UiProps(Map.of("badType", true)))).success());
            assertTrue(instance.renderTracked(module, context).success());
            try (var other = engine.openInstance()) {
                assertTrue(other.render(module, context).success());
                assertTrue(instance.render(module, context).success());
            }
        }
    }
}
