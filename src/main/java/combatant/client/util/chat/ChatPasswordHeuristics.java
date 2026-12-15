/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.chat;

import java.util.Locale;
import java.util.Set;

/**
 * Identifies argument spans of slash commands whose names suggest authentication.
 * This is a name heuristic, not a command parser or a guarantee of credential detection;
 * consumers must not treat a negative result as proof that a message contains no secrets.
 */
public enum ChatPasswordHeuristics {
    ;

    private static final Set<String> PASSWORD_COMMANDS = Set.of(
            "l", "login", "log",
            "register", "reg",
            "password", "passwd",
            "changepassword", "changepass",
            "auth", "authenticate"
    );

    /**
     * Locates the complete argument tail after a recognized command and its separating whitespace.
     * Leading whitespace before the slash is accepted; trailing whitespace is included in the span.
     *
     * @param input original chat text, possibly {@code null}
     * @return half-open UTF-16 range and lower-case command name, or {@code null} if no matching
     *         command with arguments is found
     */
    public static SensitiveRange sensitiveRange(String input) {
        if (input == null || input.isBlank()) return null;
        int length = input.length();
        int cursor = 0;
        while (cursor < length && Character.isWhitespace(input.charAt(cursor))) cursor++;
        if (cursor >= length || input.charAt(cursor) != '/') return null;

        int commandStart = ++cursor;
        while (cursor < length && !Character.isWhitespace(input.charAt(cursor))) cursor++;
        if (cursor <= commandStart) return null;

        String command = input.substring(commandStart, cursor).toLowerCase(Locale.ROOT);
        if (!isPasswordCommand(command)) return null;

        while (cursor < length && Character.isWhitespace(input.charAt(cursor))) cursor++;
        if (cursor >= length) return null;
        return new SensitiveRange(cursor, length, command);
    }

    /** Accepts exact aliases and broad authentication-related substrings of a normalized command. */
    private static boolean isPasswordCommand(String command) {
        if (PASSWORD_COMMANDS.contains(command)) return true;
        return command.contains("login")
                || command.contains("register")
                || command.contains("password")
                || command.contains("passwd")
                || command.contains("changepass");
    }

    /**
     * A half-open UTF-16 range into the original input; the input and its arguments are not retained.
     *
     * @param start inclusive offset
     * @param end exclusive offset
     * @param command command name, normalized by the detector but not validated by this record
     */
    public record SensitiveRange(int start, int end, String command) {
        /**
         * @throws IllegalArgumentException if the start is negative or the end precedes it
         */
        public SensitiveRange {
            if (start < 0 || end < start) {
                throw new IllegalArgumentException("Invalid sensitive range");
            }
        }

        /**
         * Tests for a nonempty overlap with another half-open interval. The supplied offsets are
         * not checked against the original input length.
         *
         * @param from inclusive offset
         * @param to exclusive offset
         * @return whether the intervals share at least one UTF-16 code unit
         */
        public boolean intersects(int from, int to) {
            return Math.max(start, from) < Math.min(end, to);
        }
    }
}
