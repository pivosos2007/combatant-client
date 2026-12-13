/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Interior classification of a collection of oriented closed contours. */
public enum UiFillRule {
    EVEN_ODD,
    NON_ZERO;

    public boolean contains(int winding) {
        return this == EVEN_ODD ? (winding & 1) != 0 : winding != 0;
    }
}
