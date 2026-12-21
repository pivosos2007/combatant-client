/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.runtime.animation.transport.AnimationControlPacket.*;
import static org.junit.jupiter.api.Assertions.*;

class AnimationControlPacketTest {
    @Test void exactLongIdsAndBorrowedBufferPosition() {
        long session = (1L << 54) + 1, request = session + 2, token = request + 2, revision = token + 2;
        var buffer = ByteBuffer.allocateDirect(100).position(7).limit(7 + HEADER_BYTES + COMMAND_BYTES);
        assertEquals(HEADER_BYTES + COMMAND_BYTES, encodeCommand(buffer, session, request, token, revision, COLLECT));
        var decoded = new CommandBatch(2);
        decoded.decode(buffer.asReadOnlyBuffer(), session);
        assertEquals(1, decoded.size());
        assertEquals(request, decoded.request(0));
        assertEquals(token, decoded.token(0));
        assertEquals(revision, decoded.revision(0));
        assertEquals(COLLECT, decoded.opcode(0));
        assertEquals(7, buffer.position());
        assertEquals(ByteOrder.BIG_ENDIAN, buffer.order());
    }

    @Test void malformedPacketsNeverPublishPartiallyDecodedCommands() {
        var b = ByteBuffer.allocate(HEADER_BYTES + COMMAND_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        encodeCommand(b, 1, 2, 3, 4, CANCEL_KEEP);
        var decoded = new CommandBatch(1);
        decoded.decode(b, 1);
        assertEquals(1, decoded.size());
        b.putInt(52, 1);
        assertThrows(IllegalArgumentException.class, () -> decoded.decode(b, 1));
        assertEquals(0, decoded.size());
        b.putInt(52, 0);
        assertThrows(IllegalArgumentException.class, () -> decoded.decode(b, 2));
        b.limit(b.capacity() - 1);
        assertThrows(IllegalArgumentException.class, () -> decoded.decode(b, 1));
    }

    @Test void receiptWriterPreflightsCapacityAndPublishesExactLittleEndianSpan() {
        var b = ByteBuffer.allocate(HEADER_BYTES + RECEIPT_BYTES + 9).position(3);
        var writer = new ReceiptWriter();
        assertThrows(IllegalArgumentException.class, () -> writer.begin(b, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> writer.begin(b.asReadOnlyBuffer(), 1, 1));
        writer.begin(b, 1, 1);
        writer.write(2, 3, 4, MARKER, 0, 7, 8, (1L << 54) + 1, Long.MAX_VALUE);
        assertEquals(0, writer.remaining());
        assertEquals(HEADER_BYTES + RECEIPT_BYTES, writer.finish());
        var read = b.slice().order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, read.getInt(8));
        assertEquals(RECEIPTS, read.getShort(6));
        assertEquals(7, read.getInt(HEADER_BYTES + 32));
        assertEquals((1L << 54) + 1, read.getLong(HEADER_BYTES + 40));
        assertEquals(Long.MAX_VALUE, read.getLong(HEADER_BYTES + 48));
        assertEquals(3, b.position());
    }
}
