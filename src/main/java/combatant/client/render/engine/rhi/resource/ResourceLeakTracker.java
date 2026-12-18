/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Tracks strong resource references by object identity for ownership diagnostics. The count describes
 * registration, not native liveness or successful destruction. The tracker neither closes resources
 * nor synchronizes access; callers must confine mutations and reads to their ownership thread.
 */
public final class ResourceLeakTracker {
    private final Set<Object> live = Collections.newSetFromMap(new IdentityHashMap<>());

    /**
     * Records an identity once, without acquiring or changing the native resource.
     * @param resource the object to track; null is ignored
     */
    public void register(Object resource) {
        if (resource != null) live.add(resource);
    }

    /**
     * Removes the recorded identity without closing the object.
     * @param resource the object to forget; null or an unregistered identity has no effect
     */
    public void release(Object resource) {
        if (resource != null) live.remove(resource);
    }

    /** Returns the number of registered identities, irrespective of their native state. */
    public int liveCount() {
        return live.size();
    }

    /** Removes every tracked identity without invoking resource destructors. */
    public void clear() {
        live.clear();
    }
}
