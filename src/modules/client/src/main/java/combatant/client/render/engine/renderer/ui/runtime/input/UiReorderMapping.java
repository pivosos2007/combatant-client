/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;

import java.util.ArrayList;
import java.util.Collection;

/** Stable-key reorder of a complete StringList proposal, never a transient materialized row index. */
public final class UiReorderMapping {
    private UiReorderMapping() { }

    public enum Side { BEFORE, AFTER }

    /** Resolve a logical midpoint, reversing the ordering for a reversed layout axis. */
    public static Side side(UiBounds anchorBounds, UiControlCoordinates.Axis axis, boolean reverse,
                            float x, float y) {
        if (!UiDragGeometry.valid(anchorBounds)) return null;
        double fraction = UiControlCoordinates.fraction(anchorBounds, axis, reverse, x, y);
        return Double.isFinite(fraction) ? fraction < 0.5 ? Side.BEFORE : Side.AFTER : null;
    }

    /** Initial committed iteration order is never mutated (including the ordered Set model).
     * Missing/stale keys and invalid payloads reject.
     * The anchor can be the moving key (a no-op). The binding decides actual model admission. */
    public static UiSettingEditCommand.StringList reorder(Collection<String> initial, String moving,
                                                         String anchor, Side side) {
        if (initial == null || initial.size() > UiSettingEditCommand.StringList.MAX_ENTRIES
                || moving == null || anchor == null || side == null) return null;
        var next = new ArrayList<>(initial);
        int from = next.indexOf(moving), at = next.indexOf(anchor);
        if (from < 0 || at < 0) return null;
        try {
            if (from == at) return new UiSettingEditCommand.StringList(next);
            next.remove(from);
            if (from < at) at--;
            if (side == Side.AFTER) at++;
            next.add(at, moving);
            return new UiSettingEditCommand.StringList(next);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }
}
