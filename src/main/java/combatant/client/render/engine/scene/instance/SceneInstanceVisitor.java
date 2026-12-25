/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

/**
 * Synchronous callback over visible scene instances and their resolved per-view state.
 * Do not mutate registry membership or re-enter the active traversal.
 */
@FunctionalInterface
public interface SceneInstanceVisitor {
    /**
     * Visits a live instance after publishing its visibility and LOD for this visit.
     *
     * @param instance borrowed registry-owned instance
     * @param state immutable snapshot of the resolved view state
     * @return false to stop traversal, true to continue
     */
    boolean visit(SceneAssetInstance<?> instance, SceneInstanceViewState state);
}
