/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

/**
 * Synchronous callback over live scene instances. Do not mutate registry membership or
 * re-enter the active traversal. The instance is borrowed, not transferred.
 */
@FunctionalInterface
public interface SceneInstanceCandidateVisitor {
    /**
     * Visits a candidate without requiring resolved LOD or visibility state.
     *
     * @param instance live candidate owned by the registry
     * @return false to stop traversal, true to continue
     */
    boolean visit(SceneAssetInstance<?> instance);
}
