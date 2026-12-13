/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import combatant.client.runtime.animation.storage.AnimationMemoryBudget;

import java.nio.ByteBuffer;
import java.util.Objects;

/**
 * Bounded single-producer/owner-thread packet exchange. Each slot retains its response until
 * the producer collects it; backpressure never overwrites an unconsumed packet. The owner
 * borrows the slot buffers only between begin and complete. No decode, execution, or user
 * callback runs while the handoff monitor is held. Buffer positions supplied by the producer
 * are unchanged. The owner supplies the accepted animation time, not the submitting thread.
 */
public final class AnimationCommandMailbox implements AutoCloseable {
    public static final int MAX_SLOTS = 64;
    private static final int MAX_RESPONSE_BYTES = AnimationControlPacket.HEADER_BYTES
            + AnimationControlPacket.MAX_RECEIPTS * AnimationControlPacket.RECEIPT_BYTES;
    private static final int FREE = 0, QUEUED = 1, EXECUTING = 2, READY = 3;

    public enum Kind { DEFINITIONS, PLAYBACK, CONTROL }
    public enum Result { OK, INVALID_PACKET, CAPACITY, REJECTED }
    public enum Poll { EMPTY, READY, DESTINATION_TOO_SMALL, CLOSED }

    /** Caller-owned metadata; a too-small destination reports the required byte count without consuming. */
    public static final class Response {
        private long ticket, definitionRevision;
        private int bytes;
        private Result result;
        public long ticket() { return ticket; }
        public long definitionRevision() { return definitionRevision; }
        public int bytes() { return bytes; }
        public Result result() { return result; }
    }

    private static final class Slot {
        final ByteBuffer request, response;
        int state, requestBytes, responseBytes;
        long ticket, definitionRevision;
        Kind kind;
        Result result;
        Slot(int inputBytes, int outputBytes) {
            request = ByteBuffer.allocate(inputBytes);
            response = ByteBuffer.allocate(outputBytes);
        }
    }

    private final Thread owner = Thread.currentThread();
    private final Thread producer;
    private final int inputBytes, outputBytes;
    private final AnimationMemoryBudget.Reservation reservation;
    private Slot[] slots;
    private int submitIndex, dispatchIndex, collectIndex;
    private long nextTicket;
    private boolean executing, closed;

    public AnimationCommandMailbox(Thread producer, int capacity, int inputBytes, int outputBytes,
                                   AnimationMemoryBudget budget) {
        this.producer = Objects.requireNonNull(producer);
        if (capacity < 1 || capacity > MAX_SLOTS || inputBytes < AnimationControlPacket.HEADER_BYTES
                || inputBytes > AnimationDefinitionTable.MAX_BYTES
                || outputBytes < AnimationControlPacket.HEADER_BYTES + AnimationControlPacket.RECEIPT_BYTES
                || outputBytes > MAX_RESPONSE_BYTES) throw new IllegalArgumentException("Invalid animation mailbox capacity");
        this.inputBytes = inputBytes;
        this.outputBytes = outputBytes;
        reservation = Objects.requireNonNull(budget).reserve(1024L + capacity * (256L + inputBytes + outputBytes));
        try {
            slots = new Slot[capacity];
            for (int i = 0; i < capacity; i++) slots[i] = new Slot(inputBytes, outputBytes);
        } catch (RuntimeException | Error failure) {
            reservation.close();
            throw failure;
        }
    }

    public synchronized boolean isClosed() { return closed; }
    public long reservedBytes() { return reservation.bytes(); }
    public int maxInputBytes() { return inputBytes; }
    public int maxOutputBytes() { return outputBytes; }

    /** Copies a detached packet; returns a positive ticket or zero when every slot is occupied. */
    public synchronized long offer(Kind kind, ByteBuffer source) {
        requireProducer();
        if (closed) throw new IllegalStateException("Animation mailbox closed");
        Objects.requireNonNull(kind);
        int length = Objects.requireNonNull(source).remaining();
        if (length <= 0 || length > inputBytes) throw new IllegalArgumentException("Invalid mailbox packet length");
        Slot slot = slots[submitIndex];
        if (slot.state != FREE) return 0;
        long ticket = Math.incrementExact(nextTicket);
        slot.request.clear();
        slot.request.put(0, source, source.position(), length);
        slot.kind = kind;
        slot.requestBytes = length;
        slot.ticket = ticket;
        slot.state = QUEUED;
        nextTicket = ticket;
        submitIndex = next(submitIndex);
        return ticket;
    }

    /** Owner only. Claims the next packet without holding the monitor during dispatch. */
    public synchronized boolean begin() {
        requireOwner();
        if (closed) return false;
        if (executing) throw new IllegalStateException("Animation mailbox already dispatching");
        Slot slot = slots[dispatchIndex];
        if (slot.state != QUEUED) return false;
        slot.state = EXECUTING;
        slot.request.clear().limit(slot.requestBytes);
        slot.response.clear();
        executing = true;
        return true;
    }

    public Kind kind() { return current().kind; }
    public ByteBuffer request() { return current().request; }
    public ByteBuffer response() { return current().response; }

    /** Owner only. Publishes exactly one result, after native execution has returned. */
    public synchronized void complete(Result result, int bytes, long definitionRevision) {
        Slot slot = current();
        Objects.requireNonNull(result);
        if (bytes < 0 || bytes > outputBytes || definitionRevision < 0
                || result != Result.OK && (bytes != 0 || definitionRevision != 0)
                || result == Result.OK && (slot.kind == Kind.DEFINITIONS
                    ? bytes != 0 || definitionRevision == 0 : bytes == 0 || definitionRevision != 0))
            throw new IllegalArgumentException("Invalid mailbox response metadata");
        slot.response.clear();
        slot.responseBytes = bytes;
        slot.definitionRevision = definitionRevision;
        slot.result = result;
        slot.state = READY;
        executing = false;
        dispatchIndex = next(dispatchIndex);
    }

    /** Copies a response into caller-owned storage. Insufficient output capacity is retryable. */
    public synchronized Poll poll(ByteBuffer destination, Response metadata) {
        requireProducer();
        Objects.requireNonNull(metadata);
        metadata.ticket = metadata.definitionRevision = 0;
        metadata.bytes = 0;
        metadata.result = null;
        if (closed) return Poll.CLOSED;
        Slot slot = slots[collectIndex];
        if (slot.state != READY) return Poll.EMPTY;
        Objects.requireNonNull(destination);
        if (destination.isReadOnly()) throw new IllegalArgumentException("Read-only mailbox response destination");
        metadata.ticket = slot.ticket;
        metadata.definitionRevision = slot.definitionRevision;
        metadata.bytes = slot.responseBytes;
        metadata.result = slot.result;
        if (destination.remaining() < slot.responseBytes) return Poll.DESTINATION_TOO_SMALL;
        destination.put(destination.position(), slot.response, 0, slot.responseBytes);
        slot.state = FREE;
        collectIndex = next(collectIndex);
        return Poll.READY;
    }

    private Slot current() {
        requireOwner();
        if (!executing || closed) throw new IllegalStateException("No borrowed animation mailbox request");
        return slots[dispatchIndex];
    }

    private int next(int index) { return index + 1 == slots.length ? 0 : index + 1; }
    private void requireOwner() {
        if (Thread.currentThread() != owner) throw new IllegalStateException("Animation mailbox owner thread required");
    }
    private void requireProducer() {
        if (Thread.currentThread() != producer) throw new IllegalStateException("Animation mailbox producer thread required");
    }

    /** Owner only. Revokes the exchange and discards queued or uncollected packets on session shutdown. */
    @Override public synchronized void close() {
        requireOwner();
        if (closed) return;
        closed = true;
        executing = false;
        slots = null;
        reservation.close();
    }
}
