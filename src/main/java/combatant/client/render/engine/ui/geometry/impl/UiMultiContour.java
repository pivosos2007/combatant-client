/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry.impl;

import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiMultiContourCoverage;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;

import java.util.List;
import java.util.Objects;

/** Immutable contour collection; the renderer validates topology before tessellation. */
public final class UiMultiContour implements UiMultiContourCoverage {
    private final List<UiPointSequence> contours;
    private final UiFillRule fillRule;
    private final UiRect bounds;

    public UiMultiContour(List<UiPointSequence> contours, UiFillRule fillRule) {
        this.contours = List.copyOf(contours);
        this.fillRule = Objects.requireNonNull(fillRule, "fillRule");
        this.bounds = UiMultiContourCoverage.referenceBounds(this.contours);
    }

    @Override public List<UiPointSequence> contours() { return contours; }
    @Override public UiFillRule fillRule() { return fillRule; }
    @Override public UiRect bounds() { return bounds; }
}
