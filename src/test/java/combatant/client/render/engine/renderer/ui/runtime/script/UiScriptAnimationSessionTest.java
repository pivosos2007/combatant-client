/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.animation.transport.AnimationCommandMailbox;
import combatant.client.runtime.animation.transport.AnimationDefinitionTable;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptAnimationSessionTest {
    private static final UiScriptRenderResult.Publication PUBLICATION = new UiScriptRenderResult.Publication(1, 2, 0, 3);

    private static ByteBuffer definitions(long session) {
        return ByteBuffer.allocate(AnimationDefinitionTable.HEADER_BYTES + 8).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(AnimationDefinitionTable.MAGIC).putShort((short) 1).putShort((short) 0)
                .putInt(0).putInt(2).putLong(session).putLong(1).putInt(1).putInt(0).flip();
    }

    @Test void ownerPumpsOnlyWhilePublicationIsCurrent() {
        var runtime = new UiRuntime();
        var current = new AtomicBoolean(true);
        try (var session = new UiScriptAnimationSession(runtime, PUBLICATION, current::get,
                Thread.currentThread(), 2, 2, 2, 128, 256)) {
            var endpoint = session.endpoint();
            var response = new AnimationCommandMailbox.Response();
            var destination = ByteBuffer.allocate(256);
            assertEquals(PUBLICATION, session.publication());
            assertEquals(1, endpoint.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(endpoint.sessionId())));
            assertEquals(AnimationCommandMailbox.Poll.EMPTY, endpoint.poll(destination, response));
            assertEquals(1, session.pump(10));
            assertEquals(AnimationCommandMailbox.Poll.READY, endpoint.poll(destination, response));
            assertEquals(AnimationCommandMailbox.Result.OK, response.result());
            assertEquals(1, response.definitionRevision());
            assertEquals(2, endpoint.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(endpoint.sessionId())));
            current.set(false);
            assertEquals(0, session.pump(20));
            assertTrue(endpoint.isClosed());
            assertEquals(AnimationCommandMailbox.Poll.CLOSED, endpoint.poll(destination, response));
            assertThrows(IllegalStateException.class, session::endpoint);
        } finally { runtime.releaseDocument(); }
    }

    @Test void closeRevokesEndpointAndNextPublicationHasDifferentSession() {
        var runtime = new UiRuntime();
        try {
            UiScriptAnimationSession.Endpoint retired;
            try (var first = new UiScriptAnimationSession(runtime, PUBLICATION, () -> true,
                    Thread.currentThread(), 1, 1, 1, 128, 256)) {
                retired = first.endpoint();
                assertEquals(1, retired.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(retired.sessionId())));
                assertEquals(0, retired.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(retired.sessionId())));
            }
            assertTrue(retired.isClosed());
            try (var next = new UiScriptAnimationSession(runtime,
                    new UiScriptRenderResult.Publication(1, 2, 3, 4), () -> true,
                    Thread.currentThread(), 1, 1, 1, 128, 256)) {
                var endpoint = next.endpoint();
                assertNotEquals(retired.sessionId(), endpoint.sessionId());
                assertThrows(IllegalStateException.class, () -> retired.offer(AnimationCommandMailbox.Kind.DEFINITIONS,
                        definitions(retired.sessionId())));
            }
        } finally { runtime.releaseDocument(); }
    }

    @Test void producerCannotUseNativeOwnerMethods() throws InterruptedException {
        var runtime = new UiRuntime();
        var offered = new AtomicReference<Throwable>();
        var endpointRef = new AtomicReference<UiScriptAnimationSession.Endpoint>();
        var sessionRef = new AtomicReference<UiScriptAnimationSession>();
        Thread lane = new Thread(() -> {
            try {
                var endpoint = endpointRef.get();
                assertEquals(1, endpoint.offer(AnimationCommandMailbox.Kind.DEFINITIONS, definitions(endpoint.sessionId())));
                assertThrows(IllegalStateException.class, () -> sessionRef.get().pump(0));
                assertThrows(IllegalStateException.class, () -> sessionRef.get().close());
            } catch (Throwable failure) { offered.set(failure); }
        });
        try (var session = new UiScriptAnimationSession(runtime, PUBLICATION, () -> true, lane,
                1, 1, 1, 128, 256)) {
            var endpoint = session.endpoint();
            endpointRef.set(endpoint);
            sessionRef.set(session);
            assertThrows(IllegalStateException.class, () -> endpoint.offer(AnimationCommandMailbox.Kind.DEFINITIONS,
                    definitions(endpoint.sessionId())));
            lane.start();
            lane.join();
            assertNull(offered.get());
            assertEquals(1, session.pump(0));
        } finally { runtime.releaseDocument(); }
    }
}
