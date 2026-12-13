/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.animation.driver.SpringDriver;
import combatant.client.runtime.animation.track.ScalarPlayback;
import combatant.client.runtime.animation.track.ScalarSpring;
import combatant.client.runtime.animation.transport.AnimationDefinitionTable;
import combatant.client.runtime.animation.transport.AnimationCommandMailbox;
import combatant.client.runtime.animation.transport.AnimationPlaybackPacket;
import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScalarCommandSessionTest {
    private static final long DEF = (1L << 53) + 3;
    private static final long MS = 1_000_000L;

    private static void mount(UiRuntime runtime) {
        runtime.setTree(new UiNodeSpec("root", UiNodeType.PANEL, new UiProps(Map.of("opacity", 0f)),
                UiStyle.DEFAULT, "", List.of()));
    }
    private static ByteBuffer definitions(long session, long revision) {
        var b = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(AnimationDefinitionTable.MAGIC).putShort((short) 1).putShort((short) 0);
        b.putInt(2).putInt(2).putLong(session).putLong(revision).putInt(1).putInt(0);
        b.putLong(DEF).putInt(AnimationDefinitionTable.SPRING).putInt(56);
        b.putDouble(12).putDouble(.8).putDouble(0).putDouble(1).putDouble(0).putDouble(.001).putDouble(.001);
        b.putLong(DEF + 1).putInt(AnimationDefinitionTable.RETARGET_SPRING).putInt(40);
        b.putDouble(12).putDouble(.8).putDouble(2).putDouble(.001).putDouble(.001);
        return b.flip();
    }
    private static ByteBuffer command(UiAnimationCommandSession.Address address, long request, long def, long table, int opcode) {
        var b = ByteBuffer.allocate(HEADER_BYTES + AnimationPlaybackPacket.STRIDE).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(MAGIC).putShort((short) VERSION).putShort((short) AnimationPlaybackPacket.KIND);
        b.putInt(1).putInt(0).putLong(address.session());
        b.putLong(request).putLong(address.token()).putLong(address.revision()).putLong(def).putLong(table);
        b.putInt(opcode).putInt(0);
        return b.flip();
    }
    private static int execute(UiAnimationCommandSession session, ByteBuffer command, long now) {
        var out = ByteBuffer.allocate(HEADER_BYTES + RECEIPT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(out.capacity(), session.executePlayback(command, out, now));
        return out.getInt(HEADER_BYTES + 28);
    }
    private static UiAnimationCommandSession.Address play(UiAnimationCommandSession session,
            UiAnimationCommandSession.Address route, long request, long now) {
        var out = output(1);
        assertEquals(out.capacity(), session.executePlayback(
                command(route, request, DEF, 1, AnimationPlaybackPacket.PLAY), out, now));
        assertEquals(OK, code(out, 0));
        long revision = out.getLong(HEADER_BYTES + 40);
        assertEquals(route.revision() + 1, revision);
        return new UiAnimationCommandSession.Address(route.session(), route.token(), revision);
    }

    private static ByteBuffer output(int count) {
        return ByteBuffer.allocate(HEADER_BYTES + count * RECEIPT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
    }
    private static int code(ByteBuffer b, int i) { return b.getInt(HEADER_BYTES + i * RECEIPT_BYTES + 28); }
    private static ByteBuffer control(UiAnimationCommandSession.Address route, long id, int opcode) {
        var b = ByteBuffer.allocate(HEADER_BYTES + COMMAND_BYTES);
        encodeCommand(b, route.session(), id, route.token(), route.revision(), opcode);
        return b;
    }

    private static void frame(UiRuntime runtime, long now) {
        runtime.root().state().beginMotionFrame(now);
        runtime.root().state().endMotionFrame();
    }

    @Test void playsAndRetargetsOnlyCurrentActivation() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4)) {
            mount(runtime); var node = runtime.root();
            var route = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(route.session(), 1));
            route = play(session, route, 1, 0);
            frame(runtime, 100 * MS);
            float before = node.props().number("opacity", -1);
            assertTrue(before > 0);
            assertEquals(OK, execute(session, command(route, 2, DEF + 1, 1, AnimationPlaybackPacket.RETARGET), 100 * MS));
            assertEquals(before, node.props().number("opacity", -1), 1e-6f);
            // Native restart on the same binding changes the activation revision.
            runtime.playFloatProperty(node, "opacity", new ScalarPlayback.Spring(
                    new ScalarSpring(new SpringDriver(12, .8), before, 3, 0), .001, .001), 100 * MS);
            assertEquals(AnimationPlaybackPacket.CONFLICT, execute(session,
                    command(route, 3, DEF + 1, 1, AnimationPlaybackPacket.RETARGET), 100 * MS));
            assertEquals(AnimationPlaybackPacket.CONFLICT, execute(session,
                    command(route, 4, DEF, 1, AnimationPlaybackPacket.PLAY), 100 * MS));
        } finally { runtime.releaseDocument(); }
    }

    @Test void tableReplacementReplayAndMalformedInputAreFenced() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 2)) {
            mount(runtime); var admission = session.registerScalarTarget(runtime, runtime.root(), "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            assertThrows(IllegalArgumentException.class, () -> session.installDefinitions(definitions(admission.session(), 1)));
            var bad = definitions(admission.session(), 2); bad.limit(bad.limit() - 1);
            assertThrows(IllegalArgumentException.class, () -> session.installDefinitions(bad));
            var route = play(session, admission, 1, 0);
            assertEquals(2, session.installDefinitions(definitions(route.session(), 2)));
            assertEquals(STALE, execute(session, command(route, 2, DEF, 1, AnimationPlaybackPacket.PLAY), 0));
            assertThrows(IllegalArgumentException.class, () -> execute(session,
                    command(route, 2, DEF, 2, AnimationPlaybackPacket.PLAY), 0));
            assertEquals(AnimationPlaybackPacket.INVALID_DEFINITION, execute(session,
                    command(route, 3, DEF + 1, 2, AnimationPlaybackPacket.PLAY), 0));
            assertTrue(session.forgetScalarTarget(route));
            assertEquals(STALE, execute(session, command(route, 4, DEF, 2, AnimationPlaybackPacket.PLAY), 0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void rejectsPaintAndStaleTreeWithoutWritingProperty() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 2)) {
            mount(runtime); var node = runtime.root();
            var route = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(route.session(), 1));
            node.state().beginMotionFrame(0);
            try {
                assertThrows(IllegalStateException.class, () -> execute(session,
                        command(route, 1, DEF, 1, AnimationPlaybackPacket.PLAY), 0));
            } finally { node.state().endMotionFrame(); }
            runtime.setTree(null);
            assertEquals(STALE, execute(session, command(route, 1, DEF, 1, AnimationPlaybackPacket.PLAY), 0));
            assertEquals(0f, node.props().number("opacity", -1));
        } finally { runtime.releaseDocument(); }
    }

    @Test void scalarTerminalSurvivesBackpressureAndFencesNextPlayback() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            mount(runtime); var node = runtime.root();
            var admission = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            var active = play(session, admission, 1, 0);
            long end = 20_000 * MS;
            frame(runtime, end);
            assertEquals(1f, node.props().number("opacity", -1), 1e-6f);
            var small = output(1);
            session.execute(control(active, 2, COLLECT), small, end);
            assertEquals(OUTPUT_FULL, code(small, 0));
            assertEquals(2, small.getInt(HEADER_BYTES + 32));
            assertEquals(ACTIVE, execute(session, command(active, 3, DEF, 1, AnimationPlaybackPacket.PLAY), end));
            var out = output(2);
            session.execute(control(active, 4, COLLECT), out, end);
            assertEquals(2, out.getInt(8));
            assertEquals(COMPLETION, out.getInt(HEADER_BYTES + RECEIPT_BYTES + 24));
            assertEquals(FINISHED, code(out, 1));
            session.execute(control(active, 5, COLLECT), out, end);
            assertEquals(1, out.getInt(8));
            var replacement = play(session, active, 6, end);
            session.execute(control(active, 7, CANCEL_KEEP), out, end);
            assertEquals(STALE, code(out, 0));
            session.execute(control(replacement, 8, CANCEL_KEEP), out, end);
            assertEquals(OK, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void cancelRestoreAndForgetShareTheTerminalContract() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            mount(runtime); var node = runtime.root();
            var admission = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            var active = play(session, admission, 1, 0);
            frame(runtime, 100 * MS);
            assertTrue(node.props().number("opacity", -1) > 0);
            var out = output(2);
            session.execute(control(active, 2, FORGET), out, 100 * MS);
            assertEquals(ACTIVE, code(out, 0));
            session.execute(control(active, 3, CANCEL_RESTORE), out, 100 * MS);
            assertEquals(OK, code(out, 0));
            assertEquals(0f, node.props().number("opacity", -1));
            session.execute(control(active, 4, FORGET), out, 100 * MS);
            assertEquals(ACTIVE, code(out, 0));
            session.execute(control(active, 5, COLLECT), out, 100 * MS);
            assertEquals(CANCELLED, code(out, 1));
            session.execute(control(active, 6, FORGET), out, 100 * MS);
            assertEquals(OK, code(out, 0));
            session.execute(control(active, 7, COLLECT), out, 100 * MS);
            assertEquals(STALE, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void nativeRestartRevokesReceiptWithoutCancellingReplacement() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            mount(runtime); var node = runtime.root();
            var admission = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            var active = play(session, admission, 1, 0);
            runtime.playFloatProperty(node, "opacity", new ScalarPlayback.Spring(
                    new ScalarSpring(new SpringDriver(12, .8), 0, 3, 0), .001, .001), 0);
            var out = output(2);
            session.execute(control(active, 2, CANCEL_RESTORE), out, 0);
            assertEquals(INACTIVE, code(out, 0));
            session.execute(control(active, 3, COLLECT), out, 0);
            assertEquals(REVOKED, code(out, 1));
            frame(runtime, 20_000 * MS);
            assertEquals(3f, node.props().number("opacity", -1), 1e-6f);
        } finally { runtime.releaseDocument(); }
    }

    @Test void normalWriterAndTreeRetirementDeliverRevocation() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            mount(runtime); var node = runtime.root();
            var admission = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            var active = play(session, admission, 1, 0);
            node.patchFloatProp("opacity", 0.75f);
            var out = output(2);
            session.execute(control(active, 2, COLLECT), out, 0);
            assertEquals(REVOKED, code(out, 1));
            assertEquals(.75f, node.props().number("opacity", -1));
            var replacement = play(session, active, 3, 0);
            runtime.setTree(null);
            session.execute(control(replacement, 4, COLLECT), out, 0);
            assertEquals(REVOKED, code(out, 1));
            session.execute(control(replacement, 5, FORGET), out, 0);
            assertEquals(OK, code(out, 0));
        } finally { runtime.releaseDocument(); }
    }

    @Test void immediateReducedMotionStillProducesOneCompletion() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 4)) {
            mount(runtime);
            runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.REDUCED_MOTION, true));
            var node = runtime.root();
            var admission = session.registerScalarTarget(runtime, node, "opacity", 0);
            session.installDefinitions(definitions(admission.session(), 1));
            var active = play(session, admission, 1, 0);
            assertEquals(1f, node.props().number("opacity", -1));
            var out = output(2);
            session.execute(control(active, 2, COLLECT), out, 0);
            assertEquals(REDUCED_MOTION, code(out, 1));
            session.execute(control(active, 3, COLLECT), out, 0);
            assertEquals(1, out.getInt(8));
        } finally { runtime.releaseDocument(); }
    }
    @Test void definitionReplacementBudgetFailurePreservesPreviousTableAndCloseReturnsCharge() {
        long fixed = AnimationMemoryBudget.sessionBytes(2, 4);
        long table = AnimationMemoryBudget.definitionBytes(definitions(1L, 1L).remaining());
        var budget = new AnimationMemoryBudget(fixed + table);
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(2, 4, budget)) {
            mount(runtime);
            var route = session.registerScalarTarget(runtime, runtime.root(), "opacity", 0);
            assertEquals(fixed, budget.used());
            assertEquals(1L, session.installDefinitions(definitions(route.session(), 1)));
            assertEquals(fixed + table, budget.used());
            assertThrows(AnimationMemoryBudget.Exhausted.class,
                    () -> session.installDefinitions(definitions(route.session(), 2)));
            assertEquals(fixed + table, budget.used());
            play(session, route, 1, 0);
        } finally { runtime.releaseDocument(); }
        assertEquals(0L, budget.used());
    }

    @Test void malformedDefinitionReleasesDecodeAllowance() {
        long fixed = AnimationMemoryBudget.sessionBytes(1, 1);
        var budget = new AnimationMemoryBudget(fixed + 65536L);
        try (var session = new UiAnimationCommandSession(1, 1, budget)) {
            assertThrows(IllegalArgumentException.class, () -> session.installDefinitions(ByteBuffer.allocate(32)));
            assertEquals(fixed, budget.used());
        }
        assertEquals(0L, budget.used());
    }


    @Test void mailboxOrdersDefinitionInstallBeforePlaybackAndRejectsPaint() {
        var runtime = new UiRuntime();
        try (var session = new UiAnimationCommandSession(1, 2)) {
            mount(runtime); var node = runtime.root();
            var route = session.registerScalarTarget(runtime, node, "opacity", 0);
            var box = session.openMailbox(Thread.currentThread(), 2, 256, HEADER_BYTES + 2 * RECEIPT_BYTES);
            var metadata = new AnimationCommandMailbox.Response();
            var result = output(2);
            box.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(route.session(), 1));
            box.offer(AnimationCommandMailbox.Kind.PLAYBACK, command(route, 1, DEF, 1, AnimationPlaybackPacket.PLAY));
            assertEquals(2, session.pumpMailbox(2, 0));
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
            assertEquals(AnimationCommandMailbox.Result.OK, metadata.result());
            assertEquals(1L, metadata.definitionRevision()); assertEquals(0, metadata.bytes());
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
            assertEquals(OK, code(result, 0));
            var active = new UiAnimationCommandSession.Address(route.session(), route.token(), result.getLong(HEADER_BYTES + 40));
            assertEquals(route.revision() + 1, active.revision());
            box.offer(AnimationCommandMailbox.Kind.CONTROL, control(active, 2, CANCEL_KEEP));
            node.state().beginMotionFrame(0);
            try {
                assertEquals(1, session.pumpMailbox(1, 0));
                assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
                assertEquals(AnimationCommandMailbox.Result.REJECTED, metadata.result());
            } finally { node.state().endMotionFrame(); }
            box.offer(AnimationCommandMailbox.Kind.CONTROL, control(active, 2, CANCEL_KEEP));
            assertEquals(1, session.pumpMailbox(1, 0));
            assertEquals(AnimationCommandMailbox.Poll.READY, box.poll(result, metadata));
            assertEquals(OK, code(result, 0));
        } finally { runtime.releaseDocument(); }
    }

}
