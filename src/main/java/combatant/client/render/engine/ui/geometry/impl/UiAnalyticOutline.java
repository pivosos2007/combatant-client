/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;

import java.util.Objects;

/** Signed-distance outline of a compatible resolved box. Thickness is measured in logical
 * units; path cap/join/dash rules do not apply. Bounds include the outward core support, while
 * the source box remains the paint and shader coordinate reference. No AA padding is authored.
 */
public final class UiAnalyticOutline implements UiShape {
    private final UiAnalyticBoxCoverage source;
    private final float thickness;
    private final UiStrokeAlignment alignment;
    private final UiRect bounds;

    public UiAnalyticOutline(UiAnalyticBoxCoverage source, double thickness, UiStrokeAlignment alignment) {
        this.source = Objects.requireNonNull(source, "source");
        this.alignment = Objects.requireNonNull(alignment, "alignment");
        // Squircle's implicit gradient distance is not a conservative metric at large offsets.
        if (!source.providesAnalyticBoxCoverage() || source.isSquircle())
            throw new IllegalArgumentException("Aligned outline requires circular or chamfer box coverage");
        this.thickness = (float) thickness;
        if (!Float.isFinite(this.thickness) || !(this.thickness > 0f))
            throw new IllegalArgumentException("Outline thickness must be finite and positive");
        UiRect reference = source.bounds();
        requireBounds(reference);
        double extent = alignment.outwardExtent(this.thickness);
        bounds = extent == 0 ? reference : UiRect.of(reference.x() - extent, reference.y() - extent,
                reference.width() + extent * 2, reference.height() + extent * 2);
        requireBounds(bounds);
    }

    private static void requireBounds(UiRect b) {
        if (b == null || !Float.isFinite(b.x()) || !Float.isFinite(b.y())
                || !Float.isFinite(b.width()) || !Float.isFinite(b.height())
                || !Float.isFinite(b.x() + b.width()) || !Float.isFinite(b.y() + b.height())
                || !(b.x() + b.width() > b.x()) || !(b.y() + b.height() > b.y()))
            throw new IllegalArgumentException("Invalid aligned outline bounds");
    }

    public UiAnalyticBoxCoverage source() { return source; }
    public float thickness() { return thickness; }
    public UiStrokeAlignment alignment() { return alignment; }
    @Override public UiRect bounds() { return bounds; }
}
