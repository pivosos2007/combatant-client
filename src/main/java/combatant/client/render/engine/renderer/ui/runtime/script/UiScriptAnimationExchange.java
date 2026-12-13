/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.animation.transport.AnimationCommandMailbox;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;

/** Lane-local, single-flight envelope around the existing animation packet protocol.
 * The host owns bytes 0–47 and 56–63. The synchronous script callback consumes the response
 * at offset 64, then writes request kind/length at 48/52 and replaces the payload if desired.
 * No borrowed buffer is retained by Java across invocations. */
final class UiScriptAnimationExchange {
    static final int MAGIC = 0x584d4e41; // ANMX
    static final int VERSION = 1, HEADER_BYTES = 64;
    private final UiScriptAnimationSession.Endpoint endpoint;
    private final AnimationCommandMailbox.Response response = new AnimationCommandMailbox.Response();
    private final int inputBytes, outputBytes, capacity;
    private long outstanding;
    private boolean prepared;

    UiScriptAnimationExchange(UiScriptAnimationSession.Endpoint endpoint) {
        this.endpoint = Objects.requireNonNull(endpoint);
        inputBytes = endpoint.maxInputBytes();
        outputBytes = endpoint.maxOutputBytes();
        capacity = Math.addExact(HEADER_BYTES, Math.max(inputBytes, outputBytes));
    }

    boolean matches(UiScriptAnimationSession.Endpoint candidate) { return endpoint == candidate; }
    long sessionId() { return endpoint.sessionId(); }
    int capacity() { return capacity; }

    /** False means the endpoint is retired or its previous request has no reply yet. */
    boolean prepare(ByteBuffer storage) {
        if (prepared) throw new IllegalStateException("Animation exchange already prepared");
        if (endpoint.isClosed()) return false;
        ByteBuffer b = view(storage);
        long ticket = 0, definitionRevision = 0;
        int status = 0, bytes = 0;
        if (outstanding != 0) {
            var poll = endpoint.poll(b.slice(HEADER_BYTES, outputBytes), response);
            if (poll == AnimationCommandMailbox.Poll.EMPTY || poll == AnimationCommandMailbox.Poll.CLOSED) return false;
            if (poll != AnimationCommandMailbox.Poll.READY || response.ticket() != outstanding)
                throw new IllegalStateException("Animation response identity or capacity mismatch");
            ticket = response.ticket();
            definitionRevision = response.definitionRevision();
            bytes = response.bytes();
            status = switch (response.result()) {
                case OK -> 1;
                case INVALID_PACKET -> 2;
                case CAPACITY -> 3;
                case REJECTED -> 4;
            };
            outstanding = 0;
        }
        b.putInt(0, MAGIC).putInt(4, VERSION).putLong(8, sessionId());
        b.putLong(16, ticket).putLong(24, definitionRevision).putInt(32, status).putInt(36, bytes);
        b.putInt(40, inputBytes).putInt(44, outputBytes).putInt(48, 0).putInt(52, 0).putLong(56, 0);
        prepared = true;
        return true;
    }

    /** Detaches exactly one outgoing packet before leaving the native guard. */
    void finish(ByteBuffer storage) {
        if (!prepared) throw new IllegalStateException("Animation exchange not prepared");
        prepared = false;
        if (endpoint.isClosed()) return;
        ByteBuffer b = view(storage);
        if (b.getInt(0) != MAGIC || b.getInt(4) != VERSION || b.getLong(8) != sessionId()
                || b.getInt(40) != inputBytes || b.getInt(44) != outputBytes || b.getLong(56) != 0)
            throw new IllegalArgumentException("Invalid animation exchange header");
        int kind = b.getInt(48), bytes = b.getInt(52);
        if (kind == 0 && bytes == 0) return;
        if (bytes <= 0 || bytes > inputBytes) throw new IllegalArgumentException("Invalid animation request size");
        var packetKind = switch (kind) {
            case 1 -> AnimationCommandMailbox.Kind.DEFINITIONS;
            case 2 -> AnimationCommandMailbox.Kind.PLAYBACK;
            case 3 -> AnimationCommandMailbox.Kind.CONTROL;
            default -> throw new IllegalArgumentException("Invalid animation request kind");
        };
        long ticket = endpoint.offer(packetKind, b.slice(HEADER_BYTES, bytes));
        if (ticket <= 0) throw new IllegalStateException("Animation endpoint has another producer");
        outstanding = ticket;
    }

    private ByteBuffer view(ByteBuffer storage) {
        if (storage == null || storage.isReadOnly() || storage.capacity() != capacity || storage.limit() != capacity)
            throw new IllegalStateException("Invalid animation exchange backing");
        return storage.duplicate().order(ByteOrder.LITTLE_ENDIAN);
    }
}
