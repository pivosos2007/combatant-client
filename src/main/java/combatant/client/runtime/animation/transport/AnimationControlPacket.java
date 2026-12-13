/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/** Versioned, fixed-width little-endian control and receipt transport. No clock or object references cross the wire. */
public final class AnimationControlPacket {
    private AnimationControlPacket() { }

    public static final int MAGIC = 0x4d494e41; // ANIM
    public static final int VERSION = 1;
    public static final int HEADER_BYTES = 24, COMMAND_BYTES = 32, RECEIPT_BYTES = 56;
    public static final int MAX_COMMANDS = 4096, MAX_RECEIPTS = 65536;
    public static final int COMMANDS = 1, RECEIPTS = 2;
    public static final int COLLECT = 1, CANCEL_KEEP = 2, CANCEL_RESTORE = 3, FORGET = 4;
    public static final int ACK = 1, MARKER = 2, COMPLETION = 3;
    public static final int OK = 0, STALE = 1, INACTIVE = 2, OUTPUT_FULL = 3, ACTIVE = 4;
    public static final int FINISHED = 1, CANCELLED = 2, REVOKED = 3, REDUCED_MOTION = 4, FAILED = 5;
    public static final int NO_FAILURE = 0, MARKER_CAPACITY = 1, OUTPUT_FAILURE = 2;

    private static ByteBuffer view(ByteBuffer buffer) {
        return Objects.requireNonNull(buffer).slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    private static void header(ByteBuffer b, int kind, int count, long session) {
        b.putInt(0, MAGIC); b.putShort(4, (short) VERSION); b.putShort(6, (short) kind);
        b.putInt(8, count); b.putInt(12, 0); b.putLong(16, session);
    }

    private static int validateHeader(ByteBuffer b, int kind, int stride, int max, long session) {
        if (session <= 0 || b.remaining() < HEADER_BYTES || b.getInt(0) != MAGIC
                || b.getShort(4) != VERSION || b.getShort(6) != kind || b.getInt(12) != 0
                || b.getLong(16) != session) throw new IllegalArgumentException("Invalid animation packet header/session");
        int count = b.getInt(8);
        if (count < 0 || count > max || b.remaining() != HEADER_BYTES + count * stride)
            throw new IllegalArgumentException("Invalid animation packet length/count");
        return count;
    }

    /** Detached reusable primitive command batch. Malformed input publishes an empty batch. */
    public static final class CommandBatch {
        private final long[] requests, tokens, revisions;
        private final int[] opcodes;
        private int size;

        public CommandBatch(int capacity) {
            if (capacity < 0 || capacity > MAX_COMMANDS) throw new IllegalArgumentException("Invalid command capacity");
            requests = new long[capacity]; tokens = new long[capacity]; revisions = new long[capacity];
            opcodes = new int[capacity];
        }

        public int size() { return size; }
        public long request(int i) { return requests[Objects.checkIndex(i, size)]; }
        public long token(int i) { return tokens[Objects.checkIndex(i, size)]; }
        public long revision(int i) { return revisions[Objects.checkIndex(i, size)]; }
        public int opcode(int i) { return opcodes[Objects.checkIndex(i, size)]; }

        /** Does not change the source position/order. Copies before any output may overwrite transport storage. */
        public void decode(ByteBuffer source, long session) {
            size = 0;
            ByteBuffer b = view(source);
            int count = validateHeader(b, COMMANDS, COMMAND_BYTES, requests.length, session);
            for (int i = 0, p = HEADER_BYTES; i < count; i++, p += COMMAND_BYTES) {
                long request = b.getLong(p), token = b.getLong(p + 8), revision = b.getLong(p + 16);
                int opcode = b.getInt(p + 24);
                if (request <= 0 || token <= 0 || revision <= 0 || opcode < COLLECT || opcode > FORGET
                        || b.getInt(p + 28) != 0) throw new IllegalArgumentException("Invalid animation command");
                requests[i] = request; tokens[i] = token; revisions[i] = revision; opcodes[i] = opcode;
            }
            size = count;
        }
    }

    /** Java-side command producer; JS can write the same layout with DataView and BigInt. */
    public static int encodeCommand(ByteBuffer destination, long session, long request, long token,
                                    long revision, int opcode) {
        ByteBuffer b = view(destination);
        if (b.remaining() < HEADER_BYTES + COMMAND_BYTES || session <= 0 || request <= 0 || token <= 0
                || revision <= 0 || opcode < COLLECT || opcode > FORGET)
            throw new IllegalArgumentException("Invalid animation command");
        header(b, COMMANDS, 1, session);
        b.putLong(24, request); b.putLong(32, token); b.putLong(40, revision);
        b.putInt(48, opcode); b.putInt(52, 0);
        return HEADER_BYTES + COMMAND_BYTES;
    }

    /** Borrowed output writer. Finish returns the exact packet length; caller owns publication. */
    public static final class ReceiptWriter {
        private ByteBuffer buffer;
        private long session;
        private int size, capacity;

        public void begin(ByteBuffer destination, long session, int minimumReceipts) {
            buffer = null;
            ByteBuffer b = view(destination);
            if (session <= 0 || b.isReadOnly() || b.remaining() < HEADER_BYTES || minimumReceipts < 0)
                throw new IllegalArgumentException("Invalid animation receipt buffer");
            int cap = Math.min(MAX_RECEIPTS, (b.remaining() - HEADER_BYTES) / RECEIPT_BYTES);
            if (cap < minimumReceipts) throw new IllegalArgumentException("Insufficient receipt capacity");
            buffer = b; this.session = session; size = 0; capacity = cap;
            header(b, RECEIPTS, 0, session);
        }

        public int remaining() { requireOpen(); return capacity - size; }

        public void write(long request, long token, long revision, int kind, int code,
                          int a, int b, long c, long d) {
            requireOpen();
            if (size == capacity) throw new IllegalStateException("Receipt capacity exhausted");
            int p = HEADER_BYTES + size * RECEIPT_BYTES;
            buffer.putLong(p, request); buffer.putLong(p + 8, token); buffer.putLong(p + 16, revision);
            buffer.putInt(p + 24, kind); buffer.putInt(p + 28, code);
            buffer.putInt(p + 32, a); buffer.putInt(p + 36, b);
            buffer.putLong(p + 40, c); buffer.putLong(p + 48, d);
            size++;
        }

        public int finish() {
            requireOpen(); header(buffer, RECEIPTS, size, session);
            int bytes = HEADER_BYTES + size * RECEIPT_BYTES;
            buffer = null;
            return bytes;
        }

        public void abort() { buffer = null; }
        private void requireOpen() { if (buffer == null) throw new IllegalStateException("No open receipt packet"); }
    }
}
