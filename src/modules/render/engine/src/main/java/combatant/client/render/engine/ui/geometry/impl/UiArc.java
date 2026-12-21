/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;

public final class UiArc implements UiShape {
    private final UiRect bounds;
    private final double centerX;
    private final double centerY;
    private final double radius;
    private final double startAngleDeg;
    private final double endAngleDeg;

    public UiArc(double centerX, double centerY, double radius, double startAngleDeg, double endAngleDeg) {
        radius = Math.max(0.0, radius);
        this.centerX = centerX;
        this.centerY = centerY;
        this.radius = radius;
        this.startAngleDeg = startAngleDeg;
        this.endAngleDeg = endAngleDeg;
        bounds = UiRect.of(centerX - radius, centerY - radius, radius * 2, radius * 2);
    }

    public double centerX() { return centerX; }
    public double centerY() { return centerY; }
    public double radius() { return radius; }
    public double startAngleDeg() { return startAngleDeg; }
    public double endAngleDeg() { return endAngleDeg; }
    @Override public UiRect bounds() { return bounds; }
}
