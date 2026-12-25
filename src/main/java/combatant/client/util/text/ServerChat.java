/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Submits chat messages and commands through the current local player's connection.
 *
 * <p>Submission methods use the client state on the calling thread; callers must
 * invoke them in the appropriate client context. A successful return does not
 * acknowledge receipt or execution by the server.
 */
public enum ServerChat {
    ;

    /**
     * Removes leading slashes and surrounding whitespace from a command.
     * Whitespace between leading slashes is removed as well; the command body
     * is otherwise preserved. Whitespace follows {@link Character#isWhitespace(int)}.
     *
     * @param raw command text, possibly {@code null}
     * @return command without a leading slash, or the empty string if no body remains
     */
    public static String normalizeCommand(String raw) {
        if (raw == null) return "";
        int start = 0;
        int end = raw.length();
        while (start < end) {
            int codePoint = raw.codePointAt(start);
            if (codePoint != '/' && !Character.isWhitespace(codePoint)) break;
            start += Character.charCount(codePoint);
        }
        while (end > start) {
            int codePoint = raw.codePointBefore(end);
            if (!Character.isWhitespace(codePoint)) break;
            end -= Character.charCount(codePoint);
        }
        return raw.substring(start, end);
    }

    /**
     * Submits the normalized command to the current connection.
     *
     * @param raw command text, with or without a leading slash
     * @return {@code true} if the connection's send method returned normally;
     *         {@code false} if the player or connection is absent or the normalized command is empty
     */
    public static boolean command(String raw) {
        LocalPlayer player = Minecraft.getInstance().player;
        String command = normalizeCommand(raw);
        if (player == null || player.connection == null || command.isEmpty()) return false;
        player.connection.sendCommand(command);
        return true;
    }

    /**
     * Submits a nonblank chat message without trimming or command normalization.
     *
     * @param message chat text, possibly {@code null}
     * @return {@code true} if the connection's send method returned normally;
     *         {@code false} if the player or connection is absent or the text is null or blank
     */
    public static boolean chat(String message) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || player.connection == null || message == null || message.isBlank()) return false;
        player.connection.sendChat(message);
        return true;
    }
}
