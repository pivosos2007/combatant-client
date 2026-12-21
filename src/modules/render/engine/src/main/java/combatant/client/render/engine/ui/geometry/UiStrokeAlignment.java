/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Placement of a signed-distance outline relative to its authored boundary. */
public enum UiStrokeAlignment {
    CENTER, INSIDE, OUTSIDE;

    public double outwardExtent(double thickness) {
        if (!Double.isFinite(thickness) || thickness < 0)
            throw new IllegalArgumentException("Invalid outline thickness");
        return switch (this) {
            case CENTER -> thickness * 0.5;
            case INSIDE -> 0.0;
            case OUTSIDE -> thickness;
        };
    }
}
