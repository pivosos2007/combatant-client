/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

/**
 * Immutable violation emitted by an {@link AntiCheatCheck} during a {@link HeadlessSession}.
 */
public record Violation(
        String profile,
        String check,
        Severity severity,
        long tick,
        long timeMs,
        String detail
) {
    public enum Severity {
        INFO,
        WARN,
        FLAG,
        KICK
    }

    @Override
    public String toString() {
        return "[" + profile + "/" + check + " " + severity + " @t=" + tick + " (" + timeMs + "ms)] " + detail;
    }
}
