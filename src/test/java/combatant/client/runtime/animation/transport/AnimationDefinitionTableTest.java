/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import combatant.client.runtime.animation.compiler.EasingProgram;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarRetarget;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.*;
import static org.junit.jupiter.api.Assertions.*;

class AnimationDefinitionTableTest {
    private static final long SESSION = (1L << 53) + 1, ID = (1L << 53) + 7;

    private static ByteBuffer header(int count) {
        var curves = new EasingProgram.Builder();
        curves.intern(Easing.LINEAR);
        curves.intern(new EasingCurve.CubicBezier(.25f, .1f, .25f, 1f));
        int[] words = curves.build().encode();
        var b = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) VERSION).putShort((short) 0);
        b.putInt(count).putInt(words.length).putLong(SESSION).putLong(9);
        for (int w : words) b.putInt(w);
        return b;
    }

    private static void record(ByteBuffer b, long id, int opcode, int length) {
        b.putLong(id).putInt(opcode).putInt(length);
    }
    private static void timing(ByteBuffer b, long duration) {
        b.putLong(0).putLong(duration).putLong(1).putInt(1).putInt(4);
    }
    private static void key(ByteBuffer b, long time, float value, int mode, int easing) {
        b.putLong(time).putFloat(value).putFloat(0).putFloat(0).putInt(mode).putInt(easing).putInt(0);
    }

    @Test void decodesDetachedDefinitionsAndExactLongIds() {
        var b = header(8);
        record(b, ID, TWEEN, 44); timing(b, 1000); b.putFloat(0).putFloat(1).putInt(1);
        record(b, ID + 1, KEYFRAME, 104); timing(b, 1000); b.putInt(2).putInt(0);
        key(b, 0, 0, 3, 0); key(b, 1000, 10, 0, -1);
        record(b, ID + 2, SPRING, 56); b.putDouble(12).putDouble(.8).putDouble(0).putDouble(2).putDouble(1).putDouble(.001).putDouble(.001);
        record(b, ID + 3, SMOOTHING, 40); b.putDouble(5).putDouble(1).putDouble(3).putDouble(.001).putDouble(.001);
        record(b, ID + 4, DECAY, 40); b.putDouble(2).putDouble(1).putDouble(6).putDouble(.001).putDouble(.001);
        record(b, ID + 5, RETARGET_SPRING, 40); b.putDouble(12).putDouble(.8).putDouble(5).putDouble(.001).putDouble(.001);
        record(b, ID + 6, RETARGET_SMOOTHING, 32); b.putDouble(5).putDouble(4).putDouble(.001).putDouble(.001);
        record(b, ID + 7, RETARGET_DECAY, 24); b.putDouble(3).putDouble(.001).putDouble(.001);
        b.flip();
        var table = AnimationDefinitionTable.decode(b, SESSION);
        assertEquals(0, b.position()); assertEquals(8, table.size()); assertEquals(9, table.revision());
        b.putLong(16, 0); // immutable results do not borrow the source bytes
        var tween = (ScalarPlayback.Timed) table.playback(ID);
        assertTrue(tween.definition().sample(500) > .5f);
        assertEquals(5f, ((ScalarPlayback.Timed) table.playback(ID + 1)).definition().sample(500), 1e-5f);
        assertEquals(2f, table.playback(ID + 2).terminalValue());
        assertEquals(3f, table.playback(ID + 3).terminalValue());
        assertEquals(4f, table.playback(ID + 4).terminalValue());
        assertInstanceOf(ScalarRetarget.Spring.class, table.retarget(ID + 5));
        assertInstanceOf(ScalarRetarget.Smoothing.class, table.retarget(ID + 6));
        assertInstanceOf(ScalarRetarget.Decay.class, table.retarget(ID + 7));
        assertNull(table.playback(ID + 5)); assertNull(table.retarget(ID)); assertNull(table.playback(ID - 1));
    }

    @Test void rejectsDuplicateIdsTruncatedAndTrailingRecords() {
        var b = header(2);
        record(b, ID, RETARGET_DECAY, 24); b.putDouble(2).putDouble(.1).putDouble(.1);
        int second = b.position();
        record(b, ID, RETARGET_DECAY, 24); b.putDouble(2).putDouble(.1).putDouble(.1);
        b.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(b, SESSION));
        b.putLong(second, ID + 1);
        int end = b.limit(); b.limit(end - 1);
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(b, SESSION));
        b.limit(end + 1);
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(b, SESSION));
        b.limit(end);
        assertEquals(2, AnimationDefinitionTable.decode(b, SESSION).size());
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(b, SESSION + 1));
    }

    @Test void rejectsInvalidKeyBudgetAndNonFiniteDriver() {
        var b = header(1);
        record(b, ID, KEYFRAME, 40); timing(b, 1); b.putInt(MAX_TOTAL_KEYS + 1).putInt(0); b.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(b, SESSION));
        var driver = header(1);
        record(driver, ID, RETARGET_DECAY, 24); driver.putDouble(Double.NaN).putDouble(.1).putDouble(.1); driver.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(driver, SESSION));
    }

    private static void timelineHeader(ByteBuffer b, long id, long duration, int nodes, int targets, int routes) {
        record(b, id, TIMELINE, TIMELINE_HEADER_BYTES + nodes * NODE_BYTES + routes * BINDING_BYTES);
        timing(b, duration);
        b.putInt(nodes).putInt(targets).putInt(routes).putInt(0);
    }

    private static void node(ByteBuffer b, int opcode, int arg, long value) {
        b.putInt(opcode).putInt(arg).putLong(value);
    }

    private static void route(ByteBuffer b, int leaf, int target, int priority, int mode, float weight) {
        b.putInt(leaf).putInt(target).putInt(priority).putInt(mode).putFloat(weight);
    }

    private static void linearTween(ByteBuffer b, long id) {
        record(b, id, TWEEN, 44); timing(b, 1000); b.putFloat(0).putFloat(10).putInt(0);
    }

    @Test void decodesNestedRateMarkerAndOutputRouting() {
        var b = header(2);
        linearTween(b, ID);
        timelineHeader(b, ID + 1, 1500, 7, 2, 2);
        node(b, NODE_PARALLEL, 2, 0);
        node(b, NODE_RATE, 2, 1);
        node(b, NODE_SEQUENCE, 2, 0);
        node(b, NODE_TRACK, 0, ID);
        node(b, NODE_MARKER, 17, 0);
        node(b, NODE_AT, 0, 500);
        node(b, NODE_TRACK, 0, ID);
        route(b, 0, 0, 0, 1, 1); route(b, 1, 1, 0, 2, 1);
        b.flip();
        var table = AnimationDefinitionTable.decode(b, SESSION);
        var definition = table.timeline(ID + 1);
        assertNotNull(definition);
        assertNull(table.timeline(ID)); assertNull(table.playback(ID + 1));
        assertEquals(2, definition.timeline().program().leafCount());
        assertEquals(17, definition.timeline().program().markerId(0));
        assertEquals(500, definition.timeline().program().markerTimeNanos(0));
        float[] output = new float[2];
        definition.routing().sampleInto(definition.timeline(), 250, new float[]{2, 3}, 0,
                output, 0, definition.routing().newScratch());
        assertArrayEquals(new float[]{5, 3}, output, 1e-5f);
        definition.routing().sampleInto(definition.timeline(), 750, new float[]{2, 3}, 0,
                output, 0, definition.routing().newScratch());
        assertArrayEquals(new float[]{10, 5.5f}, output, 1e-5f);
        b.putLong(16, 0);
        assertEquals(1500, definition.timeline().program().durationNanos());
    }

    @Test void rejectsForwardOrNonTimedReferencesAndInfiniteChildren() {
        var forward = header(2);
        timelineHeader(forward, ID, 1000, 1, 0, 0);
        node(forward, NODE_TRACK, 0, ID + 1);
        linearTween(forward, ID + 1); forward.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(forward, SESSION));
        var wrong = header(2);
        record(wrong, ID, RETARGET_DECAY, 24); wrong.putDouble(2).putDouble(.1).putDouble(.1);
        timelineHeader(wrong, ID + 1, 1000, 1, 0, 0); node(wrong, NODE_TRACK, 0, ID); wrong.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(wrong, SESSION));
        var infinite = header(2);
        record(infinite, ID, TWEEN, 44);
        infinite.putLong(0).putLong(1000).putLong(-1).putInt(1).putInt(4).putFloat(0).putFloat(10).putInt(0);
        timelineHeader(infinite, ID + 1, 1000, 1, 0, 0); node(infinite, NODE_TRACK, 0, ID); infinite.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(infinite, SESSION));
    }

    @Test void rejectsInvalidTreeShapeDepthAndDuration() {
        var extra = header(1);
        timelineHeader(extra, ID, 0, 2, 0, 0);
        node(extra, NODE_WAIT, 0, 0); node(extra, NODE_MARKER, 1, 0); extra.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(extra, SESSION));
        var missing = header(1);
        timelineHeader(missing, ID, 0, 1, 0, 0); node(missing, NODE_SEQUENCE, 1, 0); missing.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(missing, SESSION));
        var deep = header(1);
        timelineHeader(deep, ID, 0, 65, 0, 0);
        for (int j = 0; j < 64; j++) node(deep, NODE_AT, 0, 0);
        node(deep, NODE_WAIT, 0, 0); deep.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(deep, SESSION));
        var mismatch = header(1);
        timelineHeader(mismatch, ID, 2, 1, 0, 0); node(mismatch, NODE_WAIT, 0, 1); mismatch.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(mismatch, SESSION));
    }

    @Test void rejectsInvalidRoutingAndAggregateTargetBudget() {
        var duplicate = header(2); linearTween(duplicate, ID);
        timelineHeader(duplicate, ID + 1, 1000, 2, 2, 2);
        node(duplicate, NODE_SEQUENCE, 1, 0); node(duplicate, NODE_TRACK, 0, ID);
        route(duplicate, 0, 0, 0, 1, 1); route(duplicate, 0, 1, 0, 1, 1); duplicate.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(duplicate, SESSION));
        var budget = header(2);
        timelineHeader(budget, ID, 0, 1, MAX_TOTAL_TIMELINE_TARGETS, 0); node(budget, NODE_WAIT, 0, 0);
        timelineHeader(budget, ID + 1, 0, 1, 1, 0); node(budget, NODE_WAIT, 0, 0); budget.flip();
        assertThrows(IllegalArgumentException.class, () -> AnimationDefinitionTable.decode(budget, SESSION));
    }

}
