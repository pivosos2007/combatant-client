/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiPathSource;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiPathStrokeCoverage;
import combatant.client.render.engine.ui.material.UiStroke;

import java.util.Objects;

/** A stroke is geometry, not a material or a paint. Bounds are a conservative core envelope;
 * the shared path compiler derives the paint reference from the prepared segment geometry.
 */
public final class UiStrokedPath implements UiPathStrokeCoverage {
    private final UiPathSource source;
    private final UiStroke stroke;
    private final UiRect bounds;

    public UiStrokedPath(UiPathSource source, UiStroke stroke) {
        this.source = Objects.requireNonNull(source, "source");
        this.stroke = Objects.requireNonNull(stroke, "stroke");
        if (!Float.isFinite(stroke.thickness()) || !stroke.enabled() || stroke.cap() == null || stroke.join() == null)
            throw new IllegalArgumentException("Path stroke requires finite positive thickness, cap and join");
        UiRect b = Objects.requireNonNull(source.centerlineEnvelope(), "centerline envelope");
        if (!Float.isFinite(b.x()) || !Float.isFinite(b.y()) || !Float.isFinite(b.width()) || !Float.isFinite(b.height())
                || b.width() < 0f || b.height() < 0f)
            throw new IllegalArgumentException("Invalid path centerline envelope");
        double pad = UiStroke.halfWidth(stroke.thickness()) * Math.max(Math.sqrt(2.0), stroke.miterLimit());
        bounds = UiRect.of(b.x() - pad, b.y() - pad, b.width() + 2 * pad, b.height() + 2 * pad);
        if (!Float.isFinite(bounds.x()) || !Float.isFinite(bounds.y()) || !Float.isFinite(bounds.width())
                || !Float.isFinite(bounds.height()) || bounds.empty())
            throw new IllegalArgumentException("Path stroke bounds exceed float representation");
    }

    @Override public UiPathSource source() { return source; }
    @Override public UiStroke stroke() { return stroke; }
    @Override public UiRect bounds() { return bounds; }
}
