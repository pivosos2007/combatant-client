/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;

public final class UiEllipse implements UiAnalyticFieldCoverage {
    private final UiRect bounds;
    private final double centerX;
    private final double centerY;
    private final double radiusX;
    private final double radiusY;

    public UiEllipse(double centerX, double centerY, double radiusX, double radiusY) {
        radiusX = Math.max(0.0, radiusX);
        radiusY = Math.max(0.0, radiusY);
        this.centerX = centerX;
        this.centerY = centerY;
        this.radiusX = radiusX;
        this.radiusY = radiusY;
        bounds = UiRect.of(centerX - radiusX, centerY - radiusY, radiusX * 2, radiusY * 2);
    }

    public double centerX() { return centerX; }
    public double centerY() { return centerY; }
    public double radiusX() { return radiusX; }
    public double radiusY() { return radiusY; }
    @Override public UiRect bounds() { return bounds; }
    @Override public void describeField(Sink sink) {
        sink.ellipse(centerX, centerY, radiusX, radiusY);
    }
}
