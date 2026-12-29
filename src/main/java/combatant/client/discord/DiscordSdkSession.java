/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import com.sun.jna.Memory;
import com.sun.jna.Pointer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * Single-worker Social SDK session for desktop Rich Presence without account login.
 * The worker owns the client and pumps callbacks until close. Only one session may
 * be live at once. Process-wide callbacks remain reachable across panic cycles.
 */
final class DiscordSdkSession implements AutoCloseable {
    private static long sequence;
    private static final Completion COMPLETION = new Completion();
    private static final DiscordSdk.ConnectedUser USER_CALLBACK = COMPLETION::onUser;
    private static final int AVATAR_PNG = 2;
    // The callback token encodes an integer, so Discord_FreeFn has no allocation to release.
    private static final DiscordSdk.Release RELEASE = token -> {};
    private final DiscordSdk.Api api;
    private final Memory client = new Memory(Long.BYTES);
    private DiscordPresence.Activity sent;
    private long pending;
    private long deadline;
    private long nextUserLookup = System.nanoTime();
    private long userDeadline;
    private boolean closed;

    /**
     * Binds the client to the registered game without calling Connect. In this
     * mode the SDK sends activity through the running desktop Discord client.
     *
     * @param api loaded desktop SDK retained for all callbacks
     */
    DiscordSdkSession(DiscordSdk.Api api) {
        this.api = api;
        COMPLETION.api = api;
        api.Discord_Client_Init(client);
        try {
            api.Discord_Client_SetApplicationId(client, DiscordPresence.APPLICATION_ID);
        } catch (RuntimeException | LinkageError failure) {
            close();
            throw failure;
        }
    }

    /**
     * Dispatches SDK callbacks and replaces changed snapshots, including removal
     * of individual fields. A new request supersedes any outstanding result.
     *
     * @param activity permitted fields from the client thread
     * @return whether the latest submission completed successfully
     * @throws IOException if the SDK rejects the current activity or fails to reply in ten seconds
     */
    boolean update(DiscordPresence.Activity activity) throws IOException {
        api.Discord_RunCallbacks();
        if (!activity.equals(sent)) {
            pending = ++sequence;
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            try (var value = new Memory(Long.BYTES)) {
                api.Discord_Activity_Init(value);
                try {
                    api.Discord_Activity_SetType(value, 0);
                    setRequiredText(value, "Combatant Client", api::Discord_Activity_SetName);
                    addRepositoryButton(value);
                    setText(value, activity.details(), true);
                    if (activity.name() != null) setText(value, activity.name(), false);
                    sent = activity;
                    api.Discord_Client_UpdateRichPresence(client, value, COMPLETION, RELEASE,
                            Pointer.createConstant(pending));
                } finally {
                    api.Discord_Activity_Drop(value);
                }
            }
        }
        if (COMPLETION.completed == pending) {
            if (!COMPLETION.success) throw new IOException("Discord rejected activity");
            return true;
        }
        if (System.nanoTime() - deadline >= 0) throw new IOException("Discord SDK timeout");
        return false;
    }

    /**
     * Refreshes the local desktop account independently of activity changes.
     * A failed lookup invalidates the snapshot without tearing down Rich Presence.
     *
     * @param now worker clock in {@link System#nanoTime()} units
     * @return the last successful lookup, or null until available
     */
    DiscordUser pollUser(long now) {
        if (COMPLETION.userRequest != 0 && now - userDeadline >= 0) COMPLETION.forgetUser();
        if (now - nextUserLookup >= 0) {
            nextUserLookup = now + TimeUnit.SECONDS.toNanos(15);
            userDeadline = now + TimeUnit.SECONDS.toNanos(10);
            COMPLETION.userRequest = ++sequence;
            try {
                api.Discord_Client_GetDiscordClientConnectedUser(client, DiscordPresence.APPLICATION_ID,
                        USER_CALLBACK, RELEASE, Pointer.createConstant(COMPLETION.userRequest));
            } catch (RuntimeException | LinkageError unavailable) {
                COMPLETION.forgetUser();
            }
        }
        return COMPLETION.user;
    }

    /**
     * Adds the same public link regardless of session disclosure settings.
     * The activity retains its own copy after the temporary button is dropped.
     *
     * @param value initialized activity slot
     */
    private void addRepositoryButton(Pointer value) {
        try (var button = new Memory(Long.BYTES)) {
            api.Discord_ActivityButton_Init(button);
            try {
                setRequiredText(button, "View on GitHub", api::Discord_ActivityButton_SetLabel);
                setRequiredText(button, "https://github.com/pivosos2007/combatant-client", api::Discord_ActivityButton_SetUrl);
                api.Discord_Activity_AddButton(value, button);
            } finally {
                api.Discord_ActivityButton_Drop(button);
            }
        }
    }

    /**
     * Passes a required Discord_String by value, unlike optional detail fields.
     *
     * @param target initialized activity or button slot
     * @param text nonempty string encoded without a terminator
     * @param setter synchronous native setter that copies the borrowed bytes
     */
    private static void setRequiredText(Pointer target, String text, BiConsumer<Pointer, DiscordSdk.Text> setter) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try (var data = new Memory(bytes.length)) {
            data.write(0, bytes, 0, bytes.length);
            var span = new DiscordSdk.Text();
            span.ptr = data;
            span.size = bytes.length;
            setter.accept(target, span);
        }
    }

    /**
     * Supplies a borrowed Discord_String for the duration of a copying setter.
     * Its size excludes a terminator. Omitted fields stay unset on a fresh activity.
     *
     * @param value initialized activity slot
     * @param text nonempty display line
     * @param details selects the server line when true and the profile line otherwise
     */
    private void setText(Pointer value, String text, boolean details) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        try (var data = new Memory(bytes.length); var span = new Memory(2 * Long.BYTES)) {
            data.write(0, bytes, 0, bytes.length);
            span.setPointer(0, data);
            span.setLong(Long.BYTES, bytes.length);
            if (details) api.Discord_Activity_SetDetails(value, span);
            else api.Discord_Activity_SetState(value, span);
        }
    }

    /** Requests withdrawal once and releases the client even if dispatch fails. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        COMPLETION.forgetUser();
        try {
            if (sent != null) {
                api.Discord_Client_ClearRichPresence(client);
                api.Discord_RunCallbacks();
            }
        } finally {
            try {
                api.Discord_Client_Drop(client);
            } finally {
                client.close();
            }
        }
    }

    /**
     * The SDK transfers result ownership even for obsolete requests. The sequence
     * travels as opaque user data without allocating a native context.
     */
    private static final class Completion implements DiscordSdk.Result {
        private DiscordSdk.Api api;
        private long completed;
        private boolean success;
        private long userRequest;
        private DiscordUser user;

        private void forgetUser() {
            userRequest = 0;
            user = null;
        }

        private void onUser(Pointer result, Pointer handle, Pointer token) {
            try {
                if (userRequest == 0 || userRequest != Pointer.nativeValue(token)) return;
                forgetUser();
                if (handle == null || api.Discord_ClientResult_Successful(result) == 0) return;
                try (var span = new Memory(2 * Long.BYTES)) {
                    api.Discord_UserHandle_Username(handle, span);
                    String username = consumeText(span);
                    api.Discord_UserHandle_DisplayName(handle, span);
                    String displayName = consumeText(span);
                    api.Discord_UserHandle_AvatarUrl(handle, AVATAR_PNG, AVATAR_PNG, span);
                    String avatarUrl = consumeText(span);
                    if (!username.isBlank()) {
                        user = new DiscordUser(username, displayName.isBlank() ? username : displayName, avatarUrl);
                    }
                }
            } catch (RuntimeException | LinkageError unavailable) {
                forgetUser();
            } finally {
                try {
                    if (handle != null) api.Discord_UserHandle_Drop(handle);
                } finally {
                    api.Discord_ClientResult_Drop(result);
                }
            }
        }

        /** The SDK owns the allocator for each returned string, including empty strings. */
        private String consumeText(Pointer span) {
            Pointer data = span.getPointer(0);
            if (data == null) return "";
            try {
                int length = Math.toIntExact(span.getLong(Long.BYTES));
                return new String(data.getByteArray(0, length), StandardCharsets.UTF_8);
            } finally {
                api.Discord_Free(data);
            }
        }

        @Override
        public void invoke(Pointer result, Pointer token) {
            try {
                long id = Pointer.nativeValue(token);
                if (id > completed) {
                    success = api.Discord_ClientResult_Successful(result) != 0;
                    completed = id;
                }
            } finally {
                api.Discord_ClientResult_Drop(result);
            }
        }
    }
}
