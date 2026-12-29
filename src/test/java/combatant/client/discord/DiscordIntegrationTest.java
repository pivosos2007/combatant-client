/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.security.MessageDigest;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Covers desktop packaging and callback ownership without publishing a Discord activity. */
class DiscordIntegrationTest {
    /** Test-only access to the SDK's owned copies of buttons and UTF-8 strings. */
    interface ButtonReader extends Library {
        void Discord_Activity_GetButtons(Pointer activity, Pointer span);
        void Discord_ActivityButton_Label(Pointer button, Pointer text);
        void Discord_ActivityButton_Url(Pointer button, Pointer text);
        void Discord_Free(Pointer allocation);
    }

    /**
     * Reads the activity after the builder has released its temporary button.
     * The SDK allocates the list, each button and both strings separately.
     *
     * @param api binding that owns the activity
     * @param activity borrowed activity awaiting submission
     */
    private static void verifyButton(DiscordSdk.Api api, Pointer activity) {
        var library = ((Library.Handler) Proxy.getInvocationHandler(api)).getNativeLibrary();
        var reader = Native.load(library.getFile().getAbsolutePath(), ButtonReader.class);
        try (var span = new Memory(16); var text = new Memory(16)) {
            reader.Discord_Activity_GetButtons(activity, span);
            Pointer buttons = span.getPointer(0);
            long count = span.getLong(8);
            try {
                assertEquals(1, count);
                reader.Discord_ActivityButton_Label(buttons, text);
                assertEquals("View on GitHub", consumeText(reader, text));
                reader.Discord_ActivityButton_Url(buttons, text);
                assertEquals("https://github.com/pivosos2007/combatant-client", consumeText(reader, text));
            } finally {
                for (long i = 0; i < count; i++) api.Discord_ActivityButton_Drop(buttons.share(i * 8));
                reader.Discord_Free(buttons);
            }
        }
    }

    /** Copies an SDK string and frees its data, leaving the caller's span reusable. */
    private static String consumeText(ButtonReader reader, Pointer span) {
        Pointer data = span.getPointer(0);
        try {
            return new String(data.getByteArray(0, Math.toIntExact(span.getLong(8))), StandardCharsets.UTF_8);
        } finally {
            reader.Discord_Free(data);
        }
    }

    /** A hidden field must never survive a snapshot, even if its value is available locally. */
    @Test
    void disclosureIsIndependentAndOptIn() {
        for (boolean server : new boolean[]{true, false}) {
            for (boolean name : new boolean[]{true, false}) {
                var snapshot = DiscordPresence.Activity.create(server, null, "play.example.org:25565", name, "Player_1");
                assertEquals(server ? "Server: play.example.org:25565" : "In game", snapshot.details());
                assertEquals(name ? "Player_1" : null, snapshot.name());
            }
        }
        var empty = DiscordPresence.Activity.create(true, null, null, true, null);
        assertEquals(empty, DiscordPresence.Activity.create(true, null, "server\nname", true, "@everyone"));
        assertEquals(empty, DiscordPresence.Activity.create(false, "Private World", null, false, "Player"));
    }

    /** A local title can contain Unicode and must displace the previous multiplayer address. */
    @Test
    void worldNameUsesEnglishLabelAndPreservesUnicode() {
        var local = DiscordPresence.Activity.create(true, "Мой\nмир", "example.org", false, null);
        assertEquals("Singleplayer: Мой мир", local.details());
        assertEquals("Singleplayer", DiscordPresence.Activity.create(true, "  ", null, false, null).details());
        var longName = DiscordPresence.Activity.create(true, "🌍".repeat(40), null, false, null);
        assertEquals("Singleplayer: " + "🌍".repeat(28), longName.details());
    }

    @Test
    void selectsProcessArchitecture() {
        assertSame(DiscordSdk.WINDOWS, DiscordSdk.select("Windows 11", "amd64"));
        assertSame(DiscordSdk.WINDOWS_ARM, DiscordSdk.select("Windows 11", "aarch64"));
        assertSame(DiscordSdk.MAC, DiscordSdk.select("Mac OS X", "arm64"));
        assertSame(DiscordSdk.MAC, DiscordSdk.select("Mac OS X", "x86_64"));
        assertSame(DiscordSdk.LINUX, DiscordSdk.select("Linux", "amd64"));
        assertNull(DiscordSdk.select("Linux", "aarch64"));
        assertNull(DiscordSdk.select("Windows 10", "x86"));
    }

    @Test
    void verifiesUniversalReleaseImages() throws Exception {
        assertNotNull(getClass().getResource("/assets/combatant/discord/License-Notices.txt"));
        for (var image : DiscordSdk.values()) {
            try (var in = getClass().getResourceAsStream(image.resource)) {
                assertNotNull(in, image.resource);
                var sha = MessageDigest.getInstance("SHA-256");
                assertEquals(image.digest, HexFormat.of().formatHex(sha.digest(in.readAllBytes())));
            }
        }
    }

    /**
     * Uses the real library for client creation, copying setters, callback pumping
     * and destruction. The proxy intercepts publication before any external write.
     */
    @Test
    void nativeLifecycle() throws Exception {
        var image = DiscordSdk.current();
        assumeTrue(image != null);
        var api = image.load();
        assertNotNull(api);
        assertEquals(1, api.Discord_Client_GetVersionMajor());
        assertEquals(11, api.Discord_Client_GetVersionMinor());
        assertEquals(25943, api.Discord_Client_GetVersionPatch());
        exercise(api);
    }

    @Test
    void callbackAndPrivacyWithoutSdk() throws Exception {
        exercise(null);
    }

    /**
     * Routes synthetic results through a JNA callback trampoline. The sentinel
     * result pointer must never reach the SDK. Withholding both fields must
     * retain the application identity and closing twice must release only once.
     *
     * @param real optional SDK delegate for operations without external writes
     */
    private static void exercise(DiscordSdk.Api real) throws Exception {
        var calls = new ArrayList<String>();
        var api = (DiscordSdk.Api) Proxy.newProxyInstance(DiscordSdk.Api.class.getClassLoader(),
                new Class<?>[]{DiscordSdk.Api.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "Discord_Client_SetApplicationId" -> assertEquals(1583844744294039605L, args[1]);
                        case "Discord_Activity_SetName" -> {
                            var name = (DiscordSdk.Text) args[1];
                            calls.add(new String(name.ptr.getByteArray(0, (int) name.size), StandardCharsets.UTF_8));
                        }
                        case "Discord_Activity_SetDetails", "Discord_Activity_SetState" -> {
                            var span = (Pointer) args[1];
                            calls.add(new String(span.getPointer(0).getByteArray(0, (int) span.getLong(8)),
                                    StandardCharsets.UTF_8));
                        }
                        case "Discord_Client_UpdateRichPresence" -> {
                            if (real != null) verifyButton(real, (Pointer) args[1]);
                            calls.add("update");
                            var callback = (DiscordSdk.Result) args[2];
                            Function.getFunction(CallbackReference.getFunctionPointer(callback))
                                    .invokeVoid(new Object[]{Pointer.createConstant(1), args[4]});
                            var release = (DiscordSdk.Release) args[3];
                            Function.getFunction(CallbackReference.getFunctionPointer(release))
                                    .invokeVoid(new Object[]{args[4]});
                            return null;
                        }
                        case "Discord_ClientResult_Successful" -> { return (byte) 1; }
                        case "Discord_ClientResult_Drop" -> { calls.add("result"); return null; }
                        case "Discord_Client_ClearRichPresence" -> { calls.add("clear"); return null; }
                        case "Discord_Client_Drop" -> calls.add("drop");
                    }
                    return real == null ? null : method.invoke(real, args);
                });
        var full = DiscordPresence.Activity.create(true, null, "example.org", true, "Player");
        var local = DiscordPresence.Activity.create(true, "My World", "example.org", true, "Player");
        var hidden = DiscordPresence.Activity.create(false, "My World", null, false, "Player");
        try (var session = new DiscordSdkSession(api)) {
            assertTrue(session.update(full));
            assertTrue(session.update(full));
            assertTrue(session.update(local));
            assertTrue(session.update(hidden));
            session.close();
        }
        assertEquals(java.util.List.of("Combatant Client", "Server: example.org", "Player", "update", "result",
                "Combatant Client", "Singleplayer: My World", "Player", "update", "result",
                "Combatant Client", "In game", "update", "result", "clear", "drop"), calls);
    }
}
