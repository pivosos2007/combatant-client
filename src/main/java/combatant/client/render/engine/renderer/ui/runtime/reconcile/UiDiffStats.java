/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

// TODO: Extend reconciliation diagnostics with component mount, update, reuse, removal and invalidation counts; distinguish structural changes from paint/layout updates.
public final class UiDiffStats {
    private int mounted;
    private int reused;
    private int replaced;
    private int unmounted;
    private int skippedSubtrees;

    /** Number of immutable branch roots skipped, without visiting their descendants. */
    public int skippedSubtrees() { return skippedSubtrees; }
    void noteSkippedSubtree() { skippedSubtrees++; }

    public int mounted() {
        return mounted;
    }

    public int reused() {
        return reused;
    }

    public int replaced() {
        return replaced;
    }

    public int unmounted() {
        return unmounted;
    }

    void noteMounted() {
        mounted++;
    }

    void noteReused() {
        reused++;
    }

    void noteReplaced() {
        replaced++;
    }

    void noteUnmounted() {
        unmounted++;
    }

    public void reset() {
        mounted = 0;
        reused = 0;
        replaced = 0;
        unmounted = 0;
        skippedSubtrees = 0;
    }
}
