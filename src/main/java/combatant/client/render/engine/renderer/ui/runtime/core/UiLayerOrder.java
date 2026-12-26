/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Shared sibling paint/hit order for retained layer boundaries.
 *
 * <p>Only non-zero {@code zIndex} values on {@code layer: true} nodes change sibling order.
 * Ordering is ascending by effective z-index with original tree order as the stable tie breaker,
 * so ordered-batch consumers without layers keep the original child list and pay no allocation.
 * The render tape and hit tester both use this ordering so paint and pointer ownership agree.</p>
 */
public final class UiLayerOrder {
    private static final Comparator<UiNode> BY_Z = Comparator.comparingInt(node -> effectiveZ(node.style()));

    private UiLayerOrder() { }

    /**
     * Returns the effective stacking key of a style. Non-layer nodes always sort at zero even
     * when a dormant authored z-index remains after layer removal.
     *
     * @param style node style, or null for the default zero key
     * @return effective z-index key
     */
    public static int effectiveZ(UiStyle style) {
        return style != null && style.layer() ? style.zIndex() : 0;
    }

    /**
     * Reports whether sibling order differs from tree order.
     *
     * @param children live child list
     * @return true when at least one child has a non-zero effective z-index
     */
    public static boolean needsOrdering(List<UiNode> children) {
        if (children == null || children.size() < 2) return false;
        for (int i = 0; i < children.size(); i++) {
            if (effectiveZ(children.get(i).style()) != 0) return true;
        }
        return false;
    }

    /**
     * Returns children in paint order (back to front).
     *
     * @param children live child list; not mutated
     * @return the original list when tree order is already paint order, otherwise a stable sorted copy
     */
    public static List<UiNode> paintOrder(List<UiNode> children) {
        if (children == null || children.isEmpty()) return List.of();
        if (!needsOrdering(children)) return children;
        ArrayList<UiNode> ordered = new ArrayList<>(children);
        ordered.sort(BY_Z);
        return ordered;
    }
}
