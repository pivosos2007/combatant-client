/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.transport.AnimationCommandMailbox;
import combatant.client.runtime.animation.timeline.ScalarTimeline;
import combatant.client.runtime.animation.timeline.TimelineMarkerBuffer;
import combatant.client.runtime.animation.timeline.TimelineNode;
import combatant.client.runtime.animation.timeline.TimelineOutputBindings;
import combatant.client.runtime.animation.timeline.TimelineProgram;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarTween;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiAnimationCommandSessionTest {
    private static final long MS = 1_000_000L;

    private static UiFloatTimeline play(UiRuntime runtime) {
        runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                UiStyle.DEFAULT, "", List.of()));
        var timing = new PlaybackTiming(0, 1000 * MS, 1, PlaybackTiming.Direction.NORMAL, PlaybackTiming.Fill.BOTH);
        var program = TimelineProgram.compile(TimelineNode.parallel(
                TimelineNode.track(new ScalarTween(0, 1, timing, Easing.LINEAR)),
                TimelineNode.at(500 * MS, TimelineNode.marker(17))));
        var routing = TimelineOutputBindings.compile(program, 1,
                new TimelineOutputBindings.Binding(0, 0, 0, TimelineOutputBindings.Mode.REPLACE, 1));
        return runtime.playFloatTimeline(new ScalarTimeline(program, timing), routing,
                List.of(new UiFloatTimeline.Target(runtime.root(), "opacity")), 0);
    }

    private static void frame(UiRuntime runtime, long ms) {
        runtime.root().state().beginMotionFrame(ms * MS);
        runtime.root().state().endMotionFrame();
    }

    private static ByteBuffer command(UiAnimationCommandSession.Address address, long id, int opcode) {
        var b = ByteBuffer.allocate(HEADER_BYTES + COMMAND_BYTES);
        encodeCommand(b, address.session(), id, address.token(), address.revision(), opcode);
        return b;
    }

    private static ByteBuffer output(int count) {
        return ByteBuffer.allocate(HEADER_BYTES + RECEIPT_BYTES * count).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int kind(ByteBuffer b, int i) { return b.getInt(HEADER_BYTES + RECEIPT_BYTES * i + 24); }
    private static int code(ByteBuffer b, int i) { return b.getInt(HEADER_BYTES + RECEIPT_BYTES * i + 28); }
    private static int payload(ByteBuffer b, int i) { return b.getInt(HEADER_BYTES + RECEIPT_BYTES * i + 32); }

    @Test void terminalBackpressureDoesNotConsumeMarkersOrCompletion() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4)) {
            var group = play(runtime); var address = session.register(group);
            assertThrows(IllegalStateException.class, () -> group.drainMarkers(new TimelineMarkerBuffer(1)));
            assertThrows(IllegalStateException.class, group::pollCompletion);
            frame(runtime, 1000);
            var small = output(2);
            assertEquals(HEADER_BYTES + RECEIPT_BYTES, session.execute(command(address, 1, COLLECT), small, 1000 * MS));
            assertEquals(OUTPUT_FULL, code(small, 0));
            assertEquals(3, payload(small, 0));
            var enough = output(3);
            assertEquals(HEADER_BYTES + 3 * RECEIPT_BYTES, session.execute(command(address, 2, COLLECT), enough, 1000 * MS));
            assertEquals(ACK, kind(enough, 0)); assertEquals(OK, code(enough, 0));
            assertEquals(MARKER, kind(enough, 1)); assertEquals(17, payload(enough, 1));
            assertEquals(500 * MS, enough.getLong(HEADER_BYTES + RECEIPT_BYTES + 48));
            assertEquals(COMPLETION, kind(enough, 2)); assertEquals(FINISHED, code(enough, 2));
            assertEquals(HEADER_BYTES + RECEIPT_BYTES, session.execute(command(address, 3, COLLECT), enough, 1000 * MS));
            assertEquals(1, enough.getInt(8));
        } finally { runtime.releaseDocument(); }
    }

    @Test void staleRevisionAndReplayCannotCancelCurrentPlayback() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4)) {
            var group = play(runtime); var address = session.register(group);
            var stale = new UiAnimationCommandSession.Address(address.session(), address.token(), address.revision() + 1);
            var out = output(3);
            session.execute(command(stale, 1, CANCEL_RESTORE), out, 0);
            assertEquals(STALE, code(out, 0)); assertTrue(group.isActive());
            assertThrows(IllegalArgumentException.class, () -> session.execute(command(address, 1, CANCEL_KEEP), out, 0));
            assertTrue(group.isActive());
            session.execute(command(address, 2, FORGET), out, 0);
            assertEquals(ACTIVE, code(out, 0));
            session.execute(command(address, 3, CANCEL_RESTORE), out, 250 * MS);
            assertEquals(OK, code(out, 0)); assertFalse(group.isActive());
            assertEquals(0f, runtime.root().props().number("opacity", -1));
            session.execute(command(address, 4, COLLECT), out, 250 * MS);
            assertEquals(CANCELLED, code(out, 1));
            session.execute(command(address, 5, FORGET), out, 250 * MS);
            assertEquals(OK, code(out, 0));
            session.execute(command(address, 6, COLLECT), out, 250 * MS);
            assertEquals(STALE, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void malformedTailAndInsufficientAckCapacityRejectBeforeAnyCommand() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4)) {
            var group = play(runtime); var address = session.register(group);
            var batch = ByteBuffer.allocate(HEADER_BYTES + 2 * COMMAND_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            encodeCommand(batch, address.session(), 1, address.token(), address.revision(), CANCEL_KEEP);
            batch.putInt(8, 2);
            int p = HEADER_BYTES + COMMAND_BYTES;
            batch.putLong(p, 2); batch.putLong(p + 8, address.token()); batch.putLong(p + 16, address.revision());
            batch.putInt(p + 24, 999);
            assertThrows(IllegalArgumentException.class, () -> session.execute(batch, output(3), 0));
            assertTrue(group.isActive());
            batch.putInt(p + 24, COLLECT);
            assertThrows(IllegalArgumentException.class, () -> session.execute(batch, output(1), 0));
            assertTrue(group.isActive());
            var out = output(3);
            session.execute(batch, out, 0);
            assertEquals(3, out.getInt(8));
            assertEquals(OK, code(out, 0)); assertEquals(CANCELLED, code(out, 2));
        } finally { runtime.releaseDocument(); }
    }

    @Test void sessionCloseFencesOldPacketsAndReturnsNativeReceiptOwnership() {
        var runtime = new UiRuntime();
        try (var first = new UiAnimationCommandSession(1, 1);
             var second = new UiAnimationCommandSession(1, 1)) {
            var group = play(runtime); var old = first.register(group);
            assertThrows(IllegalStateException.class, () -> second.register(group));
            first.close();
            var fresh = second.register(group);
            assertNotEquals(old.session(), fresh.session());
            assertThrows(IllegalArgumentException.class, () -> second.execute(command(old, 1, CANCEL_KEEP), output(2), 0));
            assertTrue(group.isActive());
            second.close();
            frame(runtime, 1000);
            assertEquals(UiFloatTimeline.Completion.FINISHED, group.pollCompletion());
            assertEquals(1, group.drainMarkers(new TimelineMarkerBuffer(1)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void matchingRouteCommandsAreRejectedDuringPaintWithoutConsumingRequest() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 1)) {
            var group = play(runtime); var address = session.register(group);
            runtime.root().state().beginMotionFrame(0);
            try {
                assertThrows(IllegalStateException.class, () -> session.execute(command(address, 1, CANCEL_KEEP), output(1), 0));
                assertTrue(group.isActive());
            } finally { runtime.root().state().endMotionFrame(); }
            session.execute(command(address, 1, CANCEL_KEEP), output(1), 0);
            assertFalse(group.isActive());
        } finally { runtime.releaseDocument(); }
    }
    @Test void statisticsCountAckBackpressureAndDeliveredRecordsWithoutConsumption() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            var group = play(runtime);
            var address = session.register(group);
            assertThrows(IllegalStateException.class, () -> session.register(group));
            frame(runtime, 1000);
            var stats = new UiAnimationCommandSession.Statistics();
            session.execute(command(address, 1, COLLECT), output(1), 1000 * MS);
            session.copyStatistics(stats);
            assertEquals(1, stats.timelineRoutes());
            assertEquals(1L, stats.routeCapacityRejections());
            assertEquals(1L, stats.ackCount(OUTPUT_FULL));
            assertEquals(0L, stats.markerReceipts());
            assertEquals(0L, stats.completionReceipts());
            session.execute(command(address, 2, COLLECT), output(3), 1000 * MS);
            session.copyStatistics(stats);
            assertEquals(1L, stats.ackCount(OK));
            assertEquals(1L, stats.markerReceipts());
            assertEquals(1L, stats.completionReceipts());
            session.execute(command(address, 3, FORGET), output(1), 1000 * MS);
            session.copyStatistics(stats);
            assertEquals(0, stats.timelineRoutes());
            assertEquals(2L, stats.ackCount(OK));
            assertEquals(1L, stats.markerReceipts());
            assertEquals(1L, stats.completionReceipts());
        } finally { runtime.releaseDocument(); }
    }


    @Test void mailboxDispatchPreservesFifoBackpressureAndOwnerTimestamp() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4)) {
            var group = play(runtime); var address = session.register(group);
            var box = session.openMailbox(Thread.currentThread(), 2, 256, HEADER_BYTES + 3 * RECEIPT_BYTES);
            assertEquals(1L, box.offer(AnimationCommandMailbox.Kind.CONTROL, command(address, 1, CANCEL_KEEP)));
            assertEquals(2L, box.offer(AnimationCommandMailbox.Kind.CONTROL, command(address, 2, COLLECT)));
            assertTrue(group.isActive());
            assertEquals(1, session.pumpMailbox(1, 250 * MS));
            assertFalse(group.isActive());
            assertEquals(0L, box.offer(AnimationCommandMailbox.Kind.CONTROL, command(address, 3, FORGET)));
            var metadata = new AnimationCommandMailbox.Response();
            assertEquals(AnimationCommandMailbox.Poll.DESTINATION_TOO_SMALL, box.poll(output(0), metadata));
            assertEquals(1L, metadata.ticket());
            var result = output(3);
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
            assertEquals(OK, code(result, 0));
            assertEquals(1, session.pumpMailbox(4, 250 * MS));
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
            assertEquals(2L, metadata.ticket()); assertEquals(CANCELLED, code(result, 1));
            assertEquals(3L, box.offer(AnimationCommandMailbox.Kind.CONTROL, command(address, 3, FORGET)));
            session.close();
            assertEquals(AnimationCommandMailbox.Poll.CLOSED, box.poll(result, metadata));
            assertEquals(0L, box.reservedBytes());
        } finally { runtime.releaseDocument(); }
    }

    @Test void mailboxInvalidBatchDoesNotConsumeRequestAndLaterPacketExecutes() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 1)) {
            var group = play(runtime); var address = session.register(group);
            var box = session.openMailbox(Thread.currentThread(), 2, 256, HEADER_BYTES + 2 * RECEIPT_BYTES);
            var invalid = command(address, 1, CANCEL_KEEP).order(ByteOrder.LITTLE_ENDIAN);
            invalid.putInt(52, 1);
            box.offer(AnimationCommandMailbox.Kind.CONTROL, invalid);
            box.offer(AnimationCommandMailbox.Kind.CONTROL, command(address, 1, CANCEL_KEEP));
            assertEquals(1, session.pumpMailbox(1, 0));
            assertTrue(group.isActive());
            var metadata = new AnimationCommandMailbox.Response();
            var out = output(2);
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(out, metadata));
            assertEquals(AnimationCommandMailbox.Result.INVALID_PACKET, metadata.result());
            assertEquals(0, metadata.bytes());
            assertEquals(1, session.pumpMailbox(1, 0));
            assertFalse(group.isActive());
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(out, metadata));
            assertEquals(AnimationCommandMailbox.Result.OK, metadata.result());
            assertEquals(OK, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }

}
