/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

/** Synchronous callback over borrowed occupied cells of a spatial registry. */
@FunctionalInterface
public interface SceneSpatialSectionVisitor {
    /**
     * Receives a live section; structural registry mutation during traversal is unsupported.
     *
     * @param section borrowed occupied cell, not a detached snapshot
     * @return true to continue, false to stop traversal early
     */
    boolean visit(SceneSpatialSection section);
}
