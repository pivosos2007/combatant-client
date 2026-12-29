/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.hud;

/** Immutable HUD placement in logical/current screen anchors. */
public record HudLayout(float x, float y, HudHorizontalAnchor horizontal, HudVerticalAnchor vertical,
                        String parentId, HudParentSide parentSide, float parentOffsetX, float parentOffsetY,
                        boolean logical) {
    public HudLayout {
        if (!Float.isFinite(x) || !Float.isFinite(y)
                || !Float.isFinite(parentOffsetX) || !Float.isFinite(parentOffsetY)) {
            throw new IllegalArgumentException("HUD layout coordinates must be finite");
        }
        horizontal = horizontal == null ? HudHorizontalAnchor.FREE : horizontal;
        vertical = vertical == null ? HudVerticalAnchor.FREE : vertical;
        parentId = parentId == null || parentId.isBlank() ? null : parentId.trim();
        parentSide = parentSide == null ? HudParentSide.NONE : parentSide;
        if (parentSide != HudParentSide.NONE && parentId == null) {
            throw new IllegalArgumentException("Parent side requires a parent id");
        }
    }
    public static HudLayout free(float x, float y) {
        return new HudLayout(x, y, HudHorizontalAnchor.FREE, HudVerticalAnchor.FREE, null,
                HudParentSide.NONE, 0f, 0f, false);
    }
}
