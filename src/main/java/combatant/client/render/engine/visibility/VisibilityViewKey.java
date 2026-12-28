/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

/**
 * Identifies an independent visibility view or render pass. Results cached for one view must
 * never be reused as truth for another camera, shadow, reflection, probe or overlay view.
 */
public record VisibilityViewKey(String id) {
    public static final VisibilityViewKey PRIMARY = new VisibilityViewKey("primary");

    public VisibilityViewKey {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("visibility view id must not be blank");
        }
        id = id.trim();
    }

    public static VisibilityViewKey of(String id) {
        if (id == null) throw new IllegalArgumentException("visibility view id is required");
        String trimmed = id.trim();
        return PRIMARY.id.equals(trimmed) ? PRIMARY : new VisibilityViewKey(trimmed);
    }
}
