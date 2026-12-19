/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

/**
 * Test-only accessor exposing package-private {@link Vulcan297FastBreakTiming} to anticheat suites.
 */
public final class Vulcan297FastBreakTimingTestAccessor {
    private final Vulcan297FastBreakTiming timing = new Vulcan297FastBreakTiming();

    public void start(Object block, long nowNanos) {
        timing.start(block, nowNanos);
    }

    public void stop(Object block) {
        timing.stop(block);
    }

    public void reset() {
        timing.reset();
    }

    public boolean ready(Object block, float damagePerTick, float currentProgress,
                         float minimumProgress, long nowNanos) {
        return timing.ready(block, damagePerTick, currentProgress, minimumProgress, nowNanos);
    }
}
