/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

/**
 * Diagnostic filter selected by {@link DebugLog}. The modes select branches,
 * rather than forming an ordered severity threshold. All non-off modes permit
 * errors; the underlying logger may apply additional filtering.
 */
public enum DebugMode {
    /** Suppresses messages from the diagnostic logger. */
    OFF,
    /** Permits errors only. */
    ERROR_ONLY,
    /** Permits errors and warnings without informational branches. */
    ERROR_AND_WARNINGS,
    /** Enables the general debug and informational branch, warnings and errors. */
    INFO,
    /** Enables configuration messages, warnings and errors. */
    CONFIG,
    /** Enables render diagnostics, warnings and errors; not a thread-affinity check. */
    RENDER_THREAD,
    /** Enables server diagnostics, warnings and errors. */
    SERVERDEBUG,
    /** Enables every diagnostic branch and severity. */
    ALL
}
