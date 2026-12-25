/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.notification;

import java.util.UUID;

/** Immutable collector-local state. Times use the collector's monotonic clock, in nanoseconds. */
public record NotificationEntry(Handle handle, Enum<?> key, long revision, NotificationMessage message,
                                long createdNanos, long updatedNanos, boolean read) {
    /** Instance identity prevents cross-channel or stale remove/reinsert updates. */
    public record Handle(UUID instanceId, long sequence) { }
}
