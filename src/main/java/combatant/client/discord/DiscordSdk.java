/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import combatant.client.runtime.distribution.AndroidRuntime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Release images for the 64-bit C ABI in Discord Social SDK 1.11.25943.
 * Each image stays loaded for the JVM lifetime so native callbacks never outlive
 * their code. Only images matching the supplied release digests may be loaded.
 */
enum DiscordSdk {
    WINDOWS("windows-x86_64/discord_partner_sdk.dll", "96844824070e933c4c5da5a61eda2c9e647877a2ef6eea95f2acac06236730f2"),
    WINDOWS_ARM("windows-arm64/discord_partner_sdk.dll", "a2a5704ec2f073df20b6d808918d1671403625ea7d0f759f7b7fb91096627094"),
    LINUX("linux-x86_64/libdiscord_partner_sdk.so", "e37ceba78a5b102c99bb2dc635814d646966a872e1f9ba22c16c2fbee902ea37"),
    MAC("macos/libdiscord_partner_sdk.dylib", "a8b56eb39027a4064d286f640254b7d57d4d40f54f3064ee36c3e1f92572f049");

    final String resource;
    final String digest;
    private Api loaded;

    DiscordSdk(String file, String digest) {
        this.resource = "/assets/combatant/discord/natives/" + file;
        this.digest = digest;
    }

    /** Returns the image for the current JVM, or null on unsupported platforms. */
    static DiscordSdk current() {
        if (AndroidRuntime.isAndroid()) return null;
        return select(System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    /**
     * Maps JVM architecture names, including translated processes on Apple Silicon.
     *
     * @param os JVM operating system name
     * @param arch process architecture
     * @return the matching image or null when no compatible desktop binary exists
     */
    static DiscordSdk select(String os, String arch) {
        String system = os.toLowerCase(Locale.ROOT);
        boolean arm = arch.equalsIgnoreCase("aarch64") || arch.equalsIgnoreCase("arm64");
        if (!arm && !arch.equalsIgnoreCase("amd64") && !arch.equalsIgnoreCase("x86_64")) return null;
        if (system.startsWith("windows")) return arm ? WINDOWS_ARM : WINDOWS;
        if (system.startsWith("mac") || system.equals("darwin")) return MAC;
        return system.startsWith("linux") && !arm ? LINUX : null;
    }

    /**
     * Extracts the selected image once into a fresh private directory and binds
     * by absolute path. A missing platform resource disables publication.
     *
     * @return shared native entry points or null for an absent image
     * @throws IOException if extraction or integrity verification fails
     * @throws UnsatisfiedLinkError if the operating system cannot load the image
     */
    synchronized Api load() throws IOException {
        if (loaded != null) return loaded;
        try (var source = DiscordSdk.class.getResourceAsStream(resource)) {
            if (source == null) return null;
            Path dir = Files.createTempDirectory("combatant-discord-");
            dir.toFile().deleteOnExit();
            Path file = dir.resolve(resource.substring(resource.lastIndexOf('/') + 1));
            file.toFile().deleteOnExit();
            var sha = MessageDigest.getInstance("SHA-256");
            Files.copy(new DigestInputStream(source, sha), file);
            if (!digest.equals(HexFormat.of().formatHex(sha.digest()))) {
                throw new IOException("Unexpected Discord Social SDK image");
            }
            loaded = Native.load(file.toAbsolutePath().toString(), Api.class);
            return loaded;
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /**
     * By-value Discord_String for activity names and button fields. The caller owns the
     * UTF-8 bytes through the call and counts bytes without a terminating zero.
     */
    @Structure.FieldOrder({"ptr", "size"})
    public static final class Text extends Structure implements Structure.ByValue {
        public Pointer ptr;
        public long size;
    }

    /**
     * Subset of cdiscord.h used by the desktop presence worker. Client and activity
     * pointers address one opaque pointer slot each. Init and Drop must be paired.
     * Optional strings point to a UTF-8 pointer followed by a 64-bit byte count.
     * The SDK copies activity fields during submission and returns a one-byte C bool.
     */
    interface Api extends Library {
        int Discord_Client_GetVersionMajor();
        int Discord_Client_GetVersionMinor();
        int Discord_Client_GetVersionPatch();
        void Discord_Client_Init(Pointer client);
        void Discord_Client_SetApplicationId(Pointer client, long applicationId);
        void Discord_Client_Drop(Pointer client);
        void Discord_Activity_Init(Pointer activity);
        void Discord_Activity_SetType(Pointer activity, int type);
        void Discord_Activity_SetName(Pointer activity, Text name);
        void Discord_ActivityButton_Init(Pointer button);
        void Discord_ActivityButton_SetLabel(Pointer button, Text label);
        void Discord_ActivityButton_SetUrl(Pointer button, Text url);
        void Discord_Activity_AddButton(Pointer activity, Pointer button);
        void Discord_ActivityButton_Drop(Pointer button);
        void Discord_Activity_SetDetails(Pointer activity, Pointer text);
        void Discord_Activity_SetState(Pointer activity, Pointer text);
        void Discord_Activity_Drop(Pointer activity);
        void Discord_Client_UpdateRichPresence(Pointer client, Pointer activity, Result callback,
                                               Release freeUserData, Pointer userData);
        void Discord_Client_ClearRichPresence(Pointer client);
        void Discord_Client_GetDiscordClientConnectedUser(Pointer client, long applicationId, ConnectedUser callback,
                                                           Release freeUserData, Pointer userData);
        void Discord_UserHandle_Username(Pointer user, Pointer text);
        void Discord_UserHandle_DisplayName(Pointer user, Pointer text);
        void Discord_UserHandle_AvatarUrl(Pointer user, int animatedType, int staticType, Pointer text);
        void Discord_UserHandle_Drop(Pointer user);
        void Discord_Free(Pointer allocation);
        byte Discord_ClientResult_Successful(Pointer result);
        void Discord_ClientResult_Drop(Pointer result);
        void Discord_RunCallbacks();
    }

    /** Receives an owned client result and an opaque sequence number during callback dispatch. */
    interface Result extends Callback {
        void invoke(Pointer result, Pointer sequence);
    }

    /** Both the result and any non-null user handle transfer to the callback. */
    interface ConnectedUser extends Callback {
        void invoke(Pointer result, Pointer user, Pointer sequence);
    }

    /** Matches Discord_FreeFn when the SDK releases a completed or cancelled callback context. */
    interface Release extends Callback {
        void invoke(Pointer sequence);
    }
}
