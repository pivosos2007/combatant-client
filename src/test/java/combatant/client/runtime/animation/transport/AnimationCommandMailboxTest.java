/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import combatant.client.runtime.animation.storage.AnimationMemoryBudget;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.runtime.animation.transport.AnimationCommandMailbox.*;
import static org.junit.jupiter.api.Assertions.*;

class AnimationCommandMailboxTest {
    @Test void copiesInputAndRetainsResponseUntilAdequateDestination() {
        var budget = new AnimationMemoryBudget(10000);
        try (var box = new AnimationCommandMailbox(Thread.currentThread(), 1, 128, 128, budget)) {
            var input = ByteBuffer.allocate(16);
            input.position(4); input.limit(8); input.putInt(4, 17);
            assertEquals(1L, box.offer(Kind.CONTROL, input));
            assertEquals(4, input.position());
            input.putInt(4, 99);
            assertEquals(0L, box.offer(Kind.CONTROL, input));
            assertTrue(box.begin());
            assertEquals(Kind.CONTROL, box.kind());
            assertEquals(4, box.request().remaining());
            assertEquals(17, box.request().getInt(0));
            box.response().putInt(0, 42);
            box.complete(Result.OK, 4, 0);
            assertFalse(box.begin());
            assertEquals(0L, box.offer(Kind.PLAYBACK, input));
            var metadata = new Response();
            assertEquals(Poll.DESTINATION_TOO_SMALL, box.poll(ByteBuffer.allocate(3), metadata));
            assertEquals(1L, metadata.ticket()); assertEquals(4, metadata.bytes());
            var output = ByteBuffer.allocate(8); output.position(4);
            assertEquals(Poll.READY, box.poll(output, metadata));
            assertEquals(42, output.getInt(4)); assertEquals(4, output.position());
            assertEquals(Result.OK, metadata.result());
            assertEquals(Poll.EMPTY, box.poll(output, metadata));
            assertEquals(2L, box.offer(Kind.DEFINITIONS, input));
            assertTrue(box.begin());
            box.complete(Result.OK, 0, 9);
            assertEquals(Poll.READY, box.poll(ByteBuffer.allocate(0), metadata));
            assertEquals(9L, metadata.definitionRevision());
        }
        assertEquals(0L, budget.used());
    }

    @Test void boundedRingMaintainsFifoAcrossWrapAndCloseDiscardsPending() {
        var budget = new AnimationMemoryBudget(10000);
        var box = new AnimationCommandMailbox(Thread.currentThread(), 2, 128, 128, budget);
        try (box) {
            var input = ByteBuffer.allocate(1);
            var metadata = new Response();
            var output = ByteBuffer.allocate(0);
            for (int i = 0; i < 10; i += 2) {
                assertEquals(i + 1L, box.offer(Kind.CONTROL, input));
                assertEquals(i + 2L, box.offer(Kind.PLAYBACK, input));
                assertEquals(0L, box.offer(Kind.DEFINITIONS, input));
                assertTrue(box.begin()); assertEquals(Kind.CONTROL, box.kind());
                box.complete(Result.INVALID_PACKET, 0, 0);
                assertTrue(box.begin()); assertEquals(Kind.PLAYBACK, box.kind());
                box.complete(Result.REJECTED, 0, 0);
                assertEquals(Poll.READY, box.poll(output, metadata));
                assertEquals(i + 1L, metadata.ticket()); assertEquals(Result.INVALID_PACKET, metadata.result());
                assertEquals(Poll.READY, box.poll(output, metadata));
                assertEquals(i + 2L, metadata.ticket()); assertEquals(Result.REJECTED, metadata.result());
            }
            assertEquals(11L, box.offer(Kind.CONTROL, input));
            box.close();
            assertEquals(Poll.CLOSED, box.poll(output, metadata));
            assertFalse(box.begin());
            assertThrows(IllegalStateException.class, () -> box.offer(Kind.CONTROL, input));
        }
        assertEquals(0L, budget.used());
        assertThrows(AnimationMemoryBudget.Exhausted.class,
                () -> new AnimationCommandMailbox(Thread.currentThread(), 2, 128, 128, new AnimationMemoryBudget(1)));
    }

    @Test void producerAndOwnerExchangeDetachedBuffersAcrossThreads() throws Exception {
        var boxRef = new AtomicReference<AnimationCommandMailbox>();
        var offered = new CountDownLatch(1);
        var published = new CountDownLatch(1);
        var task = new FutureTask<Void>(() -> {
            var box = boxRef.get();
            var input = ByteBuffer.allocate(4); input.putInt(0, 123);
            assertThrows(IllegalStateException.class, box::begin);
            assertEquals(1L, box.offer(Kind.CONTROL, input));
            input.putInt(0, 456);
            offered.countDown();
            assertTrue(published.await(5, TimeUnit.SECONDS));
            var output = ByteBuffer.allocate(4);
            var metadata = new Response();
            assertEquals(Poll.READY, box.poll(output, metadata));
            assertEquals(789, output.getInt(0));
            return null;
        });
        var producer = new Thread(task, "animation-mailbox-test-producer");
        var budget = new AnimationMemoryBudget(10000);
        try (var box = new AnimationCommandMailbox(producer, 1, 128, 128, budget)) {
            boxRef.set(box);
            producer.start();
            assertTrue(offered.await(5, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> box.offer(Kind.CONTROL, ByteBuffer.allocate(1)));
            assertTrue(box.begin()); assertEquals(123, box.request().getInt(0));
            box.response().putInt(0, 789); box.complete(Result.OK, 4, 0);
            published.countDown();
            task.get(5, TimeUnit.SECONDS);
        } finally {
            published.countDown();
            producer.interrupt();
            producer.join(5000);
        }
        assertEquals(0L, budget.used());
    }
}
