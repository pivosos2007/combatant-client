/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import combatant.client.render.engine.renderer.ui.runtime.core.UiLifecycle;

/**
 * Carries lifecycle callbacks and reconciliation statistics through a tree update.
 */
// TODO: Carry lifecycle, environment and invalidation context through reconciliation without global mutable state. Ensure mount/update/unmount operations are scoped to the owning document.`
public final class UiReconcileContext {
    private final UiLifecycle lifecycle;
    private final boolean hasLifecycle;
    private UiDiffStats stats = new UiDiffStats();

    public UiReconcileContext(UiLifecycle lifecycle) {
        hasLifecycle = lifecycle != null;
        this.lifecycle = lifecycle != null ? lifecycle : new UiLifecycle() {
        };
    }

    boolean hasLifecycle() { return hasLifecycle; }

    void publishStats(UiDiffStats value) { stats = value; }

    public UiLifecycle lifecycle() {
        return lifecycle;
    }

    public UiDiffStats stats() {
        return stats;
    }
}
