/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

/**
 * Synchronous callback over borrowed spatial records. A record is live registry state,
 * not an independent snapshot. Traversal callers must not mutate the registry or reenter
 * the visibility service from the callback.
 */
@FunctionalInterface
public interface SceneSpatialVisitor {
    /**
     * Visits one candidate selected by the enclosing traversal.
     *
     * @param record borrowed live record; validity is governed by the registry and world epoch
     * @return true to continue enumeration, false to stop immediately
     */
    boolean visit(SceneSpatialRecord record);
}
