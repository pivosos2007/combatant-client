/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.debug;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;

// TODO: Expose actionable component lifecycle, binding, input and rendering diagnostics with document and component paths.
public final class UiRuntimeDiagnostics {
    private final UiPerfCounters counters = new UiPerfCounters();

    public UiPerfCounters counters() {
        return counters;
    }

    public String dump(UiNode root) {
        return UiTreeDumper.dump(root);
    }
}
