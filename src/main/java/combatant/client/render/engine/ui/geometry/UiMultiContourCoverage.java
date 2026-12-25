/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import java.util.List;

/** Closed linear contours in absolute logical coordinates; closure is implicit.
 * The sequence and its contents must stay immutable during preparation. Bounds describe
 * the entire authored reference box, not individual filled islands or their triangles.
 */
public interface UiMultiContourCoverage extends UiShape {
    List<UiPointSequence> contours();
    UiFillRule fillRule();

    static UiRect referenceBounds(List<UiPointSequence> contours) {
        if (contours == null || contours.isEmpty()) throw new IllegalArgumentException("Missing contours");
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (var contour : contours) {
            if (contour == null || contour.size() < 3) throw new IllegalArgumentException("Contour requires at least three points");
            for (int i = 0; i < contour.size(); i++) {
                double x = contour.x(i), y = contour.y(i);
                if (!Float.isFinite((float) x) || !Float.isFinite((float) y))
                    throw new IllegalArgumentException("Nonfinite contour coordinate");
                minX = Math.min(minX, x); minY = Math.min(minY, y);
                maxX = Math.max(maxX, x); maxY = Math.max(maxY, y);
            }
        }
        UiRect bounds = UiRect.of(minX, minY, maxX - minX, maxY - minY);
        if (!(bounds.width() > 0) || !(bounds.height() > 0)
                || !Float.isFinite(bounds.width()) || !Float.isFinite(bounds.height()))
            throw new IllegalArgumentException("Invalid multi-contour reference bounds");
        return bounds;
    }
}
