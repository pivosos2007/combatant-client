/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;

/** Counts only time spent on the disconnect screen, never time spent connecting. */
final class ReconnectSchedule {
    private int remaining = -1;
    private int attempts;

    boolean disconnected(int delayTicks, int maxAttempts) {
        if (attempts >= maxAttempts) return false;
        if (remaining < 0) remaining = delayTicks;
        if (remaining-- > 0) return false;
        attempts++;
        return true;
    }

    void reset() {
        remaining = -1;
        attempts = 0;
    }
}
