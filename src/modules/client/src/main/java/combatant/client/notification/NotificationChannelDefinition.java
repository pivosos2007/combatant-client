/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import combatant.client.runtime.time.MonotonicClock;
import java.time.Duration;
import java.util.Objects;

/** Storage policy of an individual collector, independent of the delivery channel. */
public record NotificationChannelDefinition(int capacity, Retention retention) {
    public NotificationChannelDefinition {
        if (capacity < 1) throw new IllegalArgumentException("Capacity must be positive");
        Objects.requireNonNull(retention, "retention");
    }

    public sealed interface Retention permits Timed, Persistent { }

    public record Timed(Duration duration) implements Retention {
        public Timed {
            if (MonotonicClock.durationNanos(duration) == 0)
                throw new IllegalArgumentException("Retention must be positive");
        }
    }

    public enum Persistent implements Retention { UNTIL_READ, UNTIL_DISMISSED }
    public enum Scope { CLIENT, SESSION, WORLD, DOCUMENT }
}
