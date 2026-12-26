/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** A bounded analytic field described in logical coordinates, independent of paint and GPU layout.
 * A provider describes exactly one field, synchronously, with conservative bounds containing it.
 * It must not retain the sink or mutate its geometry during description.
 */
public interface UiAnalyticFieldCoverage extends UiShape {
    void describeField(Sink sink);

    interface Sink {
        void islandBlob(float smoothing, int circleCount);
        void circle(double centerX, double centerY, double radius);
        void ellipse(double centerX, double centerY, double radiusX, double radiusY);
        void roundedUnion(UiRect first, float firstRadius, UiRect second, float secondRadius, float smoothing);
        void squircleUnion(UiRect first, float firstExponent, UiRect second, float secondExponent, float smoothing);
    }
}
