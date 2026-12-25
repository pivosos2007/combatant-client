/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

/**
 * Package-private contract for mesh upload targets tracked by {@link DynamicMeshWrites}.
 */
interface PendingMeshFlushTarget {
    boolean isTrackedForFlush();

    void setTrackedForFlush(boolean tracked);

    void closeMappings();

    void flushStagedUploads();
}
