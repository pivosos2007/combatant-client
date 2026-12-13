/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util;

import combatant.client.runtime.animation.clock.FrameAnimationClock;

/** Host publication and FPS metrics backed by the common presentation clock. */
public enum FastFps {
    ;

    private static final FrameAnimationClock CLOCK = new FrameAnimationClock();

    public static void onFrame() {
        long nowNanos = System.nanoTime();
        CLOCK.publish(System.currentTimeMillis(), nowNanos);
    }

    public static int getFps() { return CLOCK.view().fps(); }
    public static float getDeltaSeconds() { return CLOCK.view().frameDeltaSeconds(); }

    /** Borrowed read-only view of the same host-fed clock, not a second time source. */
    public static FrameAnimationClock.View frameTiming() { return CLOCK.view(); }

    public static void reset() { CLOCK.reset(); }
}
