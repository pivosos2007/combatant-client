/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.compiler.EasingProgram;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.transport.AnimationControlPacket;
import combatant.client.runtime.animation.transport.AnimationDefinitionTable;
import combatant.client.runtime.animation.transport.AnimationPlaybackPacket;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.TWEEN;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.TIMELINE;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.TIMELINE_HEADER_BYTES;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.NODE_BYTES;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.BINDING_BYTES;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.NODE_PARALLEL;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.NODE_TRACK;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.NODE_AT;
import static combatant.client.runtime.animation.transport.AnimationDefinitionTable.NODE_MARKER;
import static org.junit.jupiter.api.Assertions.*;

class UiTimelineCommandSessionTest {
    private static final long DEF = (1L << 53) + 11, DURATION = 1_000_000_000L;

    private static UiNode mount(UiRuntime runtime) {
        runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 2f, "custom", 3f)),
                UiStyle.DEFAULT, "", List.of()));
        return runtime.root();
    }

    private static List<UiFloatTimeline.Target> targets(UiNode node) {
        return List.of(new UiFloatTimeline.Target(node, "opacity"), new UiFloatTimeline.Target(node, "custom"));
    }

    private static void timing(ByteBuffer b) {
        b.putLong(0).putLong(DURATION).putLong(1).putInt(1).putInt(4);
    }

    private static ByteBuffer definitions(long session, long revision) {
        var builder = new EasingProgram.Builder();
        builder.intern(Easing.LINEAR);
        int[] words = builder.build().encode();
        var b = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(AnimationDefinitionTable.MAGIC).putShort((short) AnimationDefinitionTable.VERSION).putShort((short) 0);
        b.putInt(2).putInt(words.length).putLong(session).putLong(revision);
        for (int w : words) b.putInt(w);
        b.putLong(DEF).putInt(TWEEN).putInt(44); timing(b);
        b.putFloat(0).putFloat(10).putInt(0);
        b.putLong(DEF + 1).putInt(TIMELINE).putInt(TIMELINE_HEADER_BYTES + 5 * NODE_BYTES + 2 * BINDING_BYTES);
        timing(b); b.putInt(5).putInt(2).putInt(2).putInt(0);
        b.putInt(NODE_PARALLEL).putInt(3).putLong(0);
        b.putInt(NODE_TRACK).putInt(0).putLong(DEF);
        b.putInt(NODE_TRACK).putInt(0).putLong(DEF);
        b.putInt(NODE_AT).putInt(0).putLong(DURATION / 2);
        b.putInt(NODE_MARKER).putInt(17).putLong(0);
        b.putInt(0).putInt(0).putInt(0).putInt(1).putFloat(1);
        b.putInt(1).putInt(1).putInt(0).putInt(2).putFloat(1);
        return b.flip();
    }

    private static ByteBuffer playback(UiAnimationCommandSession.Address a, long request, long def, long table, int opcode) {
        var b = ByteBuffer.allocate(AnimationControlPacket.HEADER_BYTES + AnimationPlaybackPacket.STRIDE).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(AnimationControlPacket.MAGIC).putShort((short) AnimationControlPacket.VERSION).putShort((short) AnimationPlaybackPacket.KIND);
        b.putInt(1).putInt(0).putLong(a.session());
        b.putLong(request).putLong(a.token()).putLong(a.revision()).putLong(def).putLong(table).putInt(opcode).putInt(0);
        return b.flip();
    }

    private static ByteBuffer control(UiAnimationCommandSession.Address a, long request, int opcode) {
        var b = ByteBuffer.allocate(AnimationControlPacket.HEADER_BYTES + COMMAND_BYTES);
        encodeCommand(b, a.session(), request, a.token(), a.revision(), opcode);
        return b;
    }

    private static ByteBuffer output(int count) {
        return ByteBuffer.allocate(AnimationControlPacket.HEADER_BYTES + count * RECEIPT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static int code(ByteBuffer b, int index) {
        return b.getInt(AnimationControlPacket.HEADER_BYTES + index * RECEIPT_BYTES + 28);
    }

    private static UiAnimationCommandSession.Address played(UiAnimationCommandSession.Address a, ByteBuffer out) {
        assertEquals(OK, code(out, 0));
        long revision = out.getLong(AnimationControlPacket.HEADER_BYTES + 40);
        assertTrue(revision > a.revision());
        return new UiAnimationCommandSession.Address(a.session(), a.token(), revision);
    }

    private static void frame(UiRuntime runtime, long now) {
        runtime.root().state().beginMotionFrame(now);
        runtime.root().state().endMotionFrame();
    }

    @Test void admissionConsumesTargetRevisionAndDeliversTerminalReceipts() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            var node = mount(runtime);
            var a = session.registerTimelineTargets(runtime, targets(node), 0);
            session.installDefinitions(definitions(a.session(), 1));
            var out = output(3);
            session.executePlayback(playback(a, 1, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            var live = played(a, out);
            frame(runtime, DURATION / 2);
            assertEquals(5f, node.props().number("opacity", -1), 1e-5f);
            assertEquals(8f, node.props().number("custom", -1), 1e-5f);
            session.execute(control(a, 2, CANCEL_KEEP), out, DURATION / 2);
            assertEquals(STALE, code(out, 0));
            session.executePlayback(playback(a, 3, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, DURATION / 2);
            assertEquals(STALE, code(out, 0));
            frame(runtime, DURATION);
            session.execute(control(live, 4, COLLECT), out, DURATION);
            assertEquals(3, out.getInt(8));
            assertEquals(17, out.getInt(AnimationControlPacket.HEADER_BYTES + RECEIPT_BYTES + 32));
            assertEquals(FINISHED, code(out, 2));
            session.execute(control(live, 5, FORGET), out, DURATION);
            assertEquals(OK, code(out, 0));
            assertNotEquals(a.token(), session.registerTimelineTargets(runtime, targets(node), DURATION).token());
        } finally { runtime.releaseDocument(); }
    }

    @Test void conflictDoesNotConsumeCapabilityOrClaimOtherSlots() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 2)) {
            var node = mount(runtime);
            var a = session.registerTimelineTargets(runtime, targets(node), 0);
            session.installDefinitions(definitions(a.session(), 1));
            runtime.animateFloatProperty(node, "custom", 9f, 1000, Easing.LINEAR, 0);
            var out = output(2);
            session.executePlayback(playback(a, 1, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            assertEquals(AnimationPlaybackPacket.CONFLICT, code(out, 0));
            assertNull(node.props().animationOwner("opacity"));
            assertEquals(2f, node.props().number("opacity", -1));
            assertTrue(runtime.cancelFloatProperty(node, "custom", true, 0));
            session.executePlayback(playback(a, 2, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            var live = played(a, out);
            session.execute(control(live, 3, CANCEL_RESTORE), out, DURATION / 2);
            assertEquals(OK, code(out, 0));
            assertEquals(2f, node.props().number("opacity", -1));
            assertEquals(3f, node.props().number("custom", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void wrongDefinitionAndStaleTableLeavePendingRouteAvailable() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 2)) {
            var node = mount(runtime);
            var a = session.registerTimelineTargets(runtime, targets(node), 0);
            var one = session.registerTimelineTargets(runtime, List.of(targets(node).getFirst()), 0);
            session.installDefinitions(definitions(a.session(), 2));
            var out = output(1);
            session.executePlayback(playback(a, 1, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            assertEquals(STALE, code(out, 0));
            session.executePlayback(playback(a, 2, DEF, 2, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            assertEquals(AnimationPlaybackPacket.INVALID_DEFINITION, code(out, 0));
            session.executePlayback(playback(one, 3, DEF + 1, 2, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            assertEquals(AnimationPlaybackPacket.INVALID_DEFINITION, code(out, 0));
            assertNull(node.props().animationOwner("opacity"));
            session.execute(control(one, 4, FORGET), out, 0);
            assertEquals(OK, code(out, 0));
            session.executePlayback(playback(a, 5, DEF + 1, 2, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            played(a, out);
        } finally { runtime.releaseDocument(); }
    }

    @Test void preflightRejectsPaintAndTreeRetirementWithoutConsumingCommand() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 2)) {
            var node = mount(runtime);
            var a = session.registerTimelineTargets(runtime, targets(node), 0);
            session.installDefinitions(definitions(a.session(), 1));
            var out = output(1);
            node.state().beginMotionFrame(0);
            try {
                assertThrows(IllegalStateException.class, () -> session.executePlayback(
                        playback(a, 1, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0));
            } finally { node.state().endMotionFrame(); }
            runtime.setTree(null);
            session.executePlayback(playback(a, 1, DEF + 1, 1, AnimationPlaybackPacket.PLAY_TIMELINE), out, 0);
            assertEquals(STALE, code(out, 0));
            assertEquals(2f, node.props().number("opacity", -1));
            session.execute(control(a, 2, FORGET), out, 0);
            assertEquals(OK, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }
}
