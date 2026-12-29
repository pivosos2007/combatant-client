/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Pointer;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class DiscordUserTest {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final String DEFAULT = "https://cdn.discordapp.com/embed/avatars/3.png";
    private static final DiscordUser FIRST = new DiscordUser("first", "Игрок 🌍",
            "https://cdn.discordapp.com/avatars/123/a_abcdef.png");

    @Test
    void refreshesAccountWithoutRepublishingActivity() {
        try (var rpc = new Desktop(); var session = new DiscordSdkSession(rpc.api)) {
            long now = System.nanoTime();
            assertNull(session.pollUser(now));
            rpc.answer(0, FIRST, true);
            assertEquals(FIRST, session.pollUser(now + SECOND));
            assertEquals(FIRST, session.pollUser(now + 14 * SECOND));
            assertEquals(1, rpc.requests.size());
            assertEquals(FIRST, session.pollUser(now + 15 * SECOND));
            rpc.answer(1, new DiscordUser("second", "", DEFAULT), true);
            assertEquals(new DiscordUser("second", "second", DEFAULT), session.pollUser(now + 16 * SECOND));
            session.pollUser(now + 30 * SECOND);
            rpc.answer(2, null, true);
            assertNull(session.pollUser(now + 31 * SECOND));
            assertEquals(6, rpc.freed);
            assertEquals(2, rpc.handlesDropped);
            assertEquals(3, rpc.resultsDropped);
        }
    }

    @Test
    void timeoutAndRestartDiscardLateRepliesButReleaseTheirHandles() {
        try (var rpc = new Desktop()) {
            try (var session = new DiscordSdkSession(rpc.api)) {
                long now = System.nanoTime();
                session.pollUser(now);
                rpc.answer(0, FIRST, true);
                assertEquals(FIRST, session.pollUser(now + 15 * SECOND));
                assertNull(session.pollUser(now + 25 * SECOND));
                rpc.answer(1, FIRST, true);
                assertNull(session.pollUser(now + 30 * SECOND));
            }
            try (var session = new DiscordSdkSession(rpc.api)) {
                long now = System.nanoTime();
                assertNull(session.pollUser(now));
                rpc.answer(2, FIRST, true);
                assertNull(session.pollUser(now + SECOND));
                rpc.answer(3, FIRST, true);
                assertEquals(FIRST, session.pollUser(now + 2 * SECOND));
                session.pollUser(now + 15 * SECOND);
                rpc.answer(4, FIRST, false);
                assertNull(session.pollUser(now + 16 * SECOND));
                assertEquals(6, rpc.freed);
                assertEquals(5, rpc.handlesDropped);
                assertEquals(5, rpc.resultsDropped);
            }
        }
    }

    @Test
    void rejectsUntrustedUrlsAndInvalidOrOversizedResponses() {
        var foreign = new DiscordUser("name", "Name", "https://cdn.discordapp.com.example.org/avatars/1/abcd.png");
        assertTrue(foreign.downloadAvatar().isCompletedExceptionally());
        assertThrows(IOException.class, () -> DiscordUser.readPng(new ByteArrayInputStream(new byte[16])));
        byte[] oversized = new byte[2 * 1024 * 1024 + 1];
        byte[] header = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        System.arraycopy(header, 0, oversized, 0, header.length);
        assertThrows(IOException.class, () -> DiscordUser.readPng(new ByteArrayInputStream(oversized)));
    }

    private record Request(DiscordSdk.ConnectedUser callback, Pointer token) {}

    /** Simulates the native callback ABI without connecting to a Discord account. */
    private static final class Desktop implements AutoCloseable {
        private final ArrayList<Request> requests = new ArrayList<>();
        private final Memory text = new Memory(256);
        private DiscordUser reply;
        private boolean success;
        private int freed;
        private int handlesDropped;
        private int resultsDropped;

        private final DiscordSdk.Api api = (DiscordSdk.Api) Proxy.newProxyInstance(
                DiscordSdk.Api.class.getClassLoader(), new Class<?>[]{DiscordSdk.Api.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "Discord_Client_Init", "Discord_Client_SetApplicationId", "Discord_Client_Drop" -> {}
                        case "Discord_Client_GetDiscordClientConnectedUser" -> {
                            assertEquals(DiscordPresence.APPLICATION_ID, args[1]);
                            requests.add(new Request((DiscordSdk.ConnectedUser) args[2], (Pointer) args[4]));
                        }
                        case "Discord_ClientResult_Successful" -> { return (byte) (success ? 1 : 0); }
                        case "Discord_UserHandle_Username" -> write((Pointer) args[1], reply.username());
                        case "Discord_UserHandle_DisplayName" -> write((Pointer) args[1], reply.displayName());
                        case "Discord_UserHandle_AvatarUrl" -> {
                            assertEquals(2, args[1]);
                            assertEquals(2, args[2]);
                            write((Pointer) args[3], reply.avatarUrl());
                        }
                        case "Discord_Free" -> {
                            assertEquals(text, args[0]);
                            freed++;
                        }
                        case "Discord_UserHandle_Drop" -> handlesDropped++;
                        case "Discord_ClientResult_Drop" -> resultsDropped++;
                        default -> fail(method.getName());
                    }
                    return null;
                });

        private void answer(int index, DiscordUser user, boolean successful) {
            reply = user;
            success = successful;
            Request request = requests.get(index);
            Function.getFunction(CallbackReference.getFunctionPointer(request.callback()))
                    .invokeVoid(new Object[]{Pointer.createConstant(1),
                            user == null ? null : Pointer.createConstant(2), request.token()});
        }

        private void write(Pointer span, String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            text.write(0, bytes, 0, bytes.length);
            span.setPointer(0, text);
            span.setLong(Long.BYTES, bytes.length);
        }

        @Override public void close() {
            text.close();
        }
    }
}
