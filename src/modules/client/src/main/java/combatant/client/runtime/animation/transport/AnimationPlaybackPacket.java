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

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;

/** Version-1 playback command kind; scalar and group admission use the same fixed-width layout. */
public final class AnimationPlaybackPacket {
    private AnimationPlaybackPacket() { }
    public static final int KIND = 3, STRIDE = 48;
    public static final int PLAY = 1, RETARGET = 2, PLAY_TIMELINE = 3;
    public static final int INVALID_DEFINITION = 5, CONFLICT = 6, CAPACITY = 7;

    public static final class Batch {
        private final long[] requests, tokens, revisions, definitions, tableRevisions;
        private final int[] opcodes;
        private int size;
        public Batch(int capacity) {
            if (capacity < 0 || capacity > MAX_COMMANDS) throw new IllegalArgumentException("Invalid playback command capacity");
            requests = new long[capacity]; tokens = new long[capacity]; revisions = new long[capacity];
            definitions = new long[capacity]; tableRevisions = new long[capacity]; opcodes = new int[capacity];
        }
        public int size() { return size; }
        public long request(int i) { return requests[Objects.checkIndex(i, size)]; }
        public long token(int i) { return tokens[Objects.checkIndex(i, size)]; }
        public long revision(int i) { return revisions[Objects.checkIndex(i, size)]; }
        public long definition(int i) { return definitions[Objects.checkIndex(i, size)]; }
        public long tableRevision(int i) { return tableRevisions[Objects.checkIndex(i, size)]; }
        public int opcode(int i) { return opcodes[Objects.checkIndex(i, size)]; }

        public void decode(ByteBuffer source, long session) {
            size = 0;
            ByteBuffer b = Objects.requireNonNull(source).slice().order(ByteOrder.LITTLE_ENDIAN);
            if (session <= 0 || b.remaining() < HEADER_BYTES || b.getInt(0) != MAGIC || b.getShort(4) != VERSION
                    || b.getShort(6) != KIND || b.getInt(12) != 0 || b.getLong(16) != session)
                throw new IllegalArgumentException("Invalid playback packet header");
            int count = b.getInt(8);
            if (count < 0 || count > requests.length || b.remaining() != HEADER_BYTES + count * STRIDE)
                throw new IllegalArgumentException("Invalid playback packet count/length");
            for (int i = 0, p = HEADER_BYTES; i < count; i++, p += STRIDE) {
                long request = b.getLong(p), token = b.getLong(p + 8), revision = b.getLong(p + 16);
                long definition = b.getLong(p + 24), tableRevision = b.getLong(p + 32);
                int opcode = b.getInt(p + 40);
                if (request <= 0 || token <= 0 || revision <= 0 || definition <= 0 || tableRevision <= 0
                        || (opcode != PLAY && opcode != RETARGET && opcode != PLAY_TIMELINE) || b.getInt(p + 44) != 0)
                    throw new IllegalArgumentException("Invalid playback command");
                requests[i] = request; tokens[i] = token; revisions[i] = revision;
                definitions[i] = definition; tableRevisions[i] = tableRevision; opcodes[i] = opcode;
            }
            size = count;
        }
    }
}
