/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

/** Owner-affine clock. Reading a snapshot never advances time or samples the system clock. */
public interface AnimationClock {
    enum Domain { REALTIME, RENDER, GAME, MANUAL, DERIVED }

    Domain domain();

    /**
     * Immutable sample of this clock's local timeline. Epochs and timestamps are comparable
     * only within the same clock instance. Consumers must handle epoch changes before taking
     * elapsed-time differences.
     */
    ClockSnapshot snapshot();
}
