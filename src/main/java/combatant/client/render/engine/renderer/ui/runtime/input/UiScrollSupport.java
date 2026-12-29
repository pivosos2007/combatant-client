/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiState;

/** Hit helpers for runtime-owned scroll chrome. */
// TODO: Centralize scroll ownership, nested scrolling, wheel routing and drag interaction for reusable scroll containers.
public final class UiScrollSupport {
    private UiScrollSupport() {
    }

    public static UiNode scrollbarAt(UiNode root, float x, float y) {
        if (root == null) return null;
        UiState state = root.state();
        if (!state.visible() || state.disabled()) return null;
        var children = root.children();
        boolean clipped = !children.isEmpty()
                && (root.style().overflow().clips() || root.style().clip());
        boolean inside = !clipped || contains(root.bounds(), x, y);
        if (inside) {
            for (int i = children.size() - 1; i >= 0; i--) {
                UiNode child = scrollbarAt(children.get(i), x, y);
                if (child != null) return child;
            }
        }
        if (root.type() != UiNodeType.SCROLL) return null;
        UiScrollbarMetrics metrics = UiScrollbarMetrics.resolve(root);
        return metrics != null && metrics.containsTrack(x, y) ? root : null;
    }

    private static boolean contains(combatant.client.render.engine.renderer.ui.runtime.core.UiBounds bounds,
                                    float x, float y) {
        return x >= bounds.x() && x <= bounds.x() + bounds.width()
                && y >= bounds.y() && y <= bounds.y() + bounds.height();
    }
}
