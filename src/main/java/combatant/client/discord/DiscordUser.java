/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.discord;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Pattern;

/**
 * Local desktop account snapshot, independent of the public Minecraft activity.
 *
 * @param username unique Discord username
 * @param displayName preferred name, falling back to the username
 * @param avatarUrl Discord CDN URL for the static PNG, including the default avatar
 */
public record DiscordUser(String username, String displayName, String avatarUrl) {
    private static final Pattern CDN_AVATAR = Pattern.compile(
            "https://cdn\\.discordapp\\.com/(?:avatars/[0-9]+/(?:a_)?[0-9a-f]+|embed/avatars/[0-9]+)\\.png");
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    /**
     * Downloads this snapshot's avatar on demand, independently of the SDK worker.
     * Callers displaying the result should check that the avatar URL is still current.
     *
     * @return a fresh PNG byte array, or an exceptional completion if the URL or response is invalid
     *         or the download fails
     */
    public CompletableFuture<byte[]> downloadAvatar() {
        if (!CDN_AVATAR.matcher(avatarUrl).matches()) {
            return CompletableFuture.failedFuture(new IOException("Invalid Discord avatar URL"));
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                var connection = (HttpURLConnection) URI.create(avatarUrl).toURL().openConnection();
                try {
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(5000);
                    connection.setReadTimeout(5000);
                    if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                        throw new IOException("Discord avatar unavailable");
                    }
                    try (var input = connection.getInputStream()) {
                        return readPng(input);
                    }
                } finally {
                    connection.disconnect();
                }
            } catch (IOException failure) {
                throw new CompletionException(failure);
            }
        }, Thread::startVirtualThread);
    }

    static byte[] readPng(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES || bytes.length <= PNG.length
                || !Arrays.equals(bytes, 0, PNG.length, PNG, 0, PNG.length)) {
            throw new IOException("Invalid Discord avatar image");
        }
        return bytes;
    }
}
