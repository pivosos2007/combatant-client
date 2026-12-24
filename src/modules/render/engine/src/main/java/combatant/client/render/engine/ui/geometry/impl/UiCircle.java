/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiAnalyticFieldCoverage;

public final class UiCircle implements UiAnalyticFieldCoverage {
    private final UiRect bounds;
    private final double centerX;
    private final double centerY;
    private final double radius;

    public UiCircle(double centerX, double centerY, double radius) {
        radius = Math.max(0.0, radius);
        this.centerX = centerX;
        this.centerY = centerY;
        this.radius = radius;
        bounds = UiRect.of(centerX - radius, centerY - radius, radius * 2, radius * 2);
    }

    public double centerX() { return centerX; }
    public double centerY() { return centerY; }
    public double radius() { return radius; }
    @Override public UiRect bounds() { return bounds; }

    @Override public void describeField(Sink sink) {
        sink.islandBlob(0f, 1);
        sink.circle(centerX, centerY, radius);
    }
}
