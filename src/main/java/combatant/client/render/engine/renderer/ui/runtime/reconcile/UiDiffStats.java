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
    private int changedChildLists;
    private boolean layoutInputsChanged;
    private boolean renderFlagsChanged;

    /** Topology changes invalidate the key index, render tape and layout. */
    public boolean topologyChanged() { return mounted != 0 || unmounted != 0 || changedChildLists != 0; }
    public boolean layoutChanged() { return topologyChanged() || layoutInputsChanged; }
    public boolean renderProgramChanged() { return topologyChanged() || renderFlagsChanged; }
    public int changedChildLists() { return changedChildLists; }

    void noteChangedChildList() { changedChildLists++; }
    void noteLayoutInputsChanged() { layoutInputsChanged = true; }
    void noteRenderFlagsChanged() { renderFlagsChanged = true; }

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
        changedChildLists = 0;
        layoutInputsChanged = renderFlagsChanged = false;
    }
}
