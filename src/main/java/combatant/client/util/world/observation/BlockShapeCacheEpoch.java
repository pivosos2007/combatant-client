/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

/** Version of the vanilla block-state shape cache, shared by all client worlds. */
public final class BlockShapeCacheEpoch {
    private static long revision;
    private static int activeUpdates;

    private BlockShapeCacheEpoch() { }

    public static synchronized void beginUpdate() {
        activeUpdates++;
        revision++;
    }

    public static synchronized void endUpdate() {
        activeUpdates--;
    }

    public static synchronized long stableRevision() {
        return activeUpdates == 0 ? revision : -1;
    }

    public static synchronized boolean current(long expected) {
        return expected >= 0 && activeUpdates == 0 && revision == expected;
    }
}
