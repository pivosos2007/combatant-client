/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

/** Synchronous visitor for coarse occupied cell groups; false stops traversal. */
@FunctionalInterface
public interface SceneSpatialGroupVisitor {
    boolean visit(SceneSpatialGroup group);
}
