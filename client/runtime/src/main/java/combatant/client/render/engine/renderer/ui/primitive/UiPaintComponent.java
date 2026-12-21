/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.geometry.UiAnalyticBoxCoverage;
import combatant.client.render.engine.ui.geometry.UiPathSource;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.geometry.impl.UiStrokedPath;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;

import java.util.Objects;

/** Plain color paint of a supported logical coverage; no shader material instance is required. */
public final class UiPaintComponent {
    private UiPaintComponent() {}

    public static UiDrawOperation paint(UiShape geometry, UiPaint paint) {
        return new PaintOperation(geometry, paint);
    }

    public static UiDrawOperation stroke(UiPathSource path, UiStroke stroke, UiPaint paint) {
        return paint(new UiStrokedPath(path, stroke), paint);
    }

    public static UiDrawOperation outline(UiAnalyticBoxCoverage box, double thickness,
                                          UiStrokeAlignment alignment, UiPaint paint) {
        return paint(new UiAnalyticOutline(box, thickness, alignment), paint);
    }

    public record PaintOperation(UiShape geometry, UiPaint paint) implements UiDrawOperation {
        public PaintOperation {
            Objects.requireNonNull(geometry, "geometry");
            Objects.requireNonNull(paint, "paint");
        }
        @Override public void encode(UiDrawContext context) { context.coverage().paint(geometry, paint); }
    }
}
