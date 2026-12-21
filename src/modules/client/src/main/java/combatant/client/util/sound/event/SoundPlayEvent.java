/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound.event;

import combatant.client.events.Event;
import combatant.client.util.sound.SoundRequest;

/**
 * Cancellable pre-play event dispatched synchronously on the playback caller's thread.
 * The request is mutable during dispatch, before playback captures its accepted parameters.
 * Later edits cannot affect that playback; concurrent mutation during dispatch or capture
 * is unsupported.
 */
public final class SoundPlayEvent extends Event {
    private final SoundRequest request;

    /**
     * Creates an event retaining the supplied request without copying it.
     * @param request mutable parameters for this dispatch; callers must supply a non-null request
     */
    public SoundPlayEvent(SoundRequest request) {
        this.request = request;
    }

    /**
     * Returns the same request shared by listeners of this event.
     * @return mutable parameters for synchronous event handling
     */
    public SoundRequest request() {
        return request;
    }
}
