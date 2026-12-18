/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import org.junit.jupiter.api.Test;

import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class SvgVectorPlanTest {
    @Test
    void solidPaintIsIndependentOfCoverageAndImplicitClosure() {
        var path = new Path2D.Double();
        path.moveTo(5, 5);
        path.lineTo(35, 5);
        path.lineTo(35, 35);
        path.lineTo(5, 35);
        var layer = SvgVectorPlan.prepare(path, 0x80C03020, .1);
        assertNotNull(layer);
        assertEquals(4, layer.points());
        assertEquals(0x80C03020, layer.paint().solidColor());
        assertTrue(layer.mesh().hasBoundaryFringe());
        assertNotNull(SvgVectorPlan.finish(List.of(layer), 40, 40));
    }

    @Test
    void nestedEvenOddContoursRetainTheirSharedCoverage() {
        var path = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        path.append(new Rectangle2D.Double(4, 4, 80, 80), false);
        path.append(new Rectangle2D.Double(24, 24, 40, 40), false);
        var layer = SvgVectorPlan.prepare(path, 0xFF40A0FF, .1);
        assertNotNull(layer);
        assertEquals(8, layer.points());
        assertTrue(layer.mesh().hasBoundaryFringe());
    }

    @Test
    void gradientPaintReferenceDoesNotChangeMeshCoverageBounds() {
        var gradient = new combatant.client.render.engine.ui.material.UiGradient(
                new combatant.client.render.engine.ui.material.UiGradient.AffineLinear(1, .5f, -.2f),
                combatant.client.render.engine.ui.material.UiGradientStops.of(new float[]{0, 1},
                        new int[]{0xffff0000, 0xff0000ff},
                        combatant.client.render.engine.ui.material.UiGradientStops.Spread.PAD,
                        combatant.client.render.engine.ui.material.UiGradientStops.Interpolation.STRAIGHT_SRGB));
        var reference = combatant.client.render.engine.ui.geometry.UiRect.of(0, 0, 100, 80);
        var paint = combatant.client.render.engine.ui.material.UiPaint.gradient(gradient);
        var layer = SvgVectorPlan.prepare(new Rectangle2D.Double(30, 20, 30, 30), paint, reference, .1);
        assertNotNull(layer);
        assertSame(paint, layer.paint());
        assertEquals(reference, layer.reference());
        assertEquals(30, layer.mesh().bounds().x());
        assertEquals(20, layer.mesh().bounds().y());
        assertNotNull(SvgVectorPlan.finish(List.of(layer), 100, 80));
    }

    @Test
    void unsupportedGeometryRejectsTheWholePlan() {
        var crossed = new Path2D.Double();
        crossed.moveTo(0, 0);
        crossed.lineTo(20, 20);
        crossed.lineTo(0, 20);
        crossed.lineTo(20, 0);
        crossed.closePath();
        assertNull(SvgVectorPlan.prepare(crossed, 0xFFFFFFFF, .1));
        var good = SvgVectorPlan.prepare(new Rectangle2D.Double(0, 0, 30, 30), 0xFFFFFFFF, .1);
        assertNotNull(good);
        assertNull(SvgVectorPlan.finish(Arrays.asList(good, null), 40, 40));
        assertNull(SvgVectorPlan.finish(java.util.Collections.nCopies(17, good), 40, 40));
    }

    @Test
    void complexityBudgetDoesNotTruncateAContour() {
        var path = new Path2D.Double();
        for (int i = 0; i < 160; i++) {
            double angle = i * Math.PI * 2 / 160;
            double x = 50 + 40 * Math.cos(angle), y = 50 + 40 * Math.sin(angle);
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.closePath();
        assertNull(SvgVectorPlan.prepare(path, 0xFFFFFFFF, .1));
    }
}
