/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** A single closed path contour; its actual fill reference is computed after flattening. */
public interface UiPathFillCoverage extends UiPathSource {
    boolean closed();

    static boolean supports(UiPathFillCoverage geometry) {
        return geometry != null && geometry.closed();
    }
}
