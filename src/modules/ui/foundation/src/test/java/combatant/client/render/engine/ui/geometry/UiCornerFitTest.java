/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

import combatant.client.render.engine.ui.geometry.impl.UiBoxPathBuilder;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiCornerFitTest {
    private static final float EPSILON = 0.0001f;

    @Test
    void asymmetricCircularCornerMayCrossCenterWithoutClampingOtherCorners() {
        var box = UiBoxShape.rect(0, 0, 100, 100)
                .corners(UiCornerSpec.rounded(80), UiCornerSpec.rounded(10),
                        UiCornerSpec.rounded(5), UiCornerSpec.rounded(15)).build();
        assertEquals(80f, box.topLeft().radiusX(), EPSILON);
        assertEquals(10f, box.topRight().radiusX(), EPSILON);
        assertTrue(box.supportsAnalyticClip());
        assertTrue(box.supportsCircularCorners());
        float[] radii = new float[4];
        UiCornerFit.normalizeCircular(100, 100, 80, 10, 5, 15, radii);
        assertArrayEquals(new float[]{80, 10, 5, 15}, radii, EPSILON);
        double[] contour = new double[256];
        assertTrue(UiBoxPathBuilder.write(box, contour, 128) > 4);
        assertEquals(80.0, contour[0], EPSILON);
        assertEquals(0.0, contour[1], EPSILON);
    }

    @Test
    void oneOverlapFactorPreservesEveryAxisAndAuthoredBuilder() {
        var box = UiBoxShape.rect(0, 0, 100, 50)
                .corners(UiCornerSpec.rounded(80, 20), UiCornerSpec.rounded(80, 10),
                        UiCornerSpec.rounded(40, 30), UiCornerSpec.rounded(20, 20)).build();
        assertEquals(50f, box.topLeft().radiusX(), EPSILON);
        assertEquals(12.5f, box.topLeft().radiusY(), EPSILON);
        assertEquals(25f, box.bottomRight().radiusX(), EPSILON);
        assertEquals(18.75f, box.bottomRight().radiusY(), EPSILON);
        assertFalse(box.supportsCircularCorners());
        assertFalse(box.supportsAnalyticClip());
        var edited = box.toBuilder().topRight(UiCornerSpec.SQUARE).build();
        assertEquals(80f, edited.topLeft().radiusX(), EPSILON);
        assertEquals(20f, edited.topLeft().radiusY(), EPSILON);
        assertEquals(40f, edited.bottomRight().radiusX(), EPSILON);
    }

    @Test
    void chamferAxesAgreeWithCanonicalBoxAndContour() {
        var box = UiBoxShape.rect(0, 0, 80, 100)
                .corners(UiCornerSpec.chamfered(60, 20), UiCornerSpec.chamfered(40, 10),
                        UiCornerSpec.chamfered(15, 20), UiCornerSpec.chamfered(5, 10)).build();
        float[] axes = new float[8];
        UiCornerFit.normalizeAxes(80, 100, 60, 20, 40, 10, 15, 20, 5, 10, axes);
        assertTrue(box.supportsChamferCorners());
        assertTrue(box.supportsAnalyticClip());
        assertArrayEquals(new float[]{48, 32, 12, 4, 16, 8, 16, 8}, axes, EPSILON);
        for (int i = 0; i < 4; i++) {
            assertEquals(axes[i], box.corner(i).cutX(), EPSILON);
            assertEquals(axes[i + 4], box.corner(i).cutY(), EPSILON);
        }
        double[] contour = new double[32];
        assertTrue(UiBoxPathBuilder.write(box, contour, 16) >= 4);
        assertEquals(48.0, contour[0], EPSILON);
    }

    @Test
    void nativeDecoratedEdgesKeepTheirQuadrantLocalContract() {
        var box = UiBoxShape.rect(0, 0, 80, 60).topLeft(UiCornerSpec.rounded(100, 100))
                .top(UiEdgeSpec.protrusionCenter(10, 5)).build();
        assertEquals(40f, box.topLeft().radiusX(), EPSILON);
        assertEquals(30f, box.topLeft().radiusY(), EPSILON);
        assertFalse(box.supportsAnalyticClip());
        float[] glass = new float[4];
        UiCornerFit.normalizeQuadrantCircular(80, 60, 100, 10, 5, 15, glass);
        assertArrayEquals(new float[]{30, 10, 5, 15}, glass, EPSILON);
    }

    @Test
    void invalidAndDegenerateCornersDoNotReserveSideLength() {
        var box = UiBoxShape.rect(0, 0, 100, 100)
                .corners(UiCornerSpec.rounded(Double.NaN, 20), UiCornerSpec.rounded(30, 0),
                        UiCornerSpec.chamfered(0, 40), UiCornerSpec.rounded(80)).build();
        assertSame(UiCornerSpec.SQUARE, box.topLeft());
        assertSame(UiCornerSpec.SQUARE, box.topRight());
        assertSame(UiCornerSpec.SQUARE, box.bottomRight());
        assertEquals(80f, box.bottomLeft().radiusX(), EPSILON);
        float[] radii = new float[4];
        UiCornerFit.normalizeCircular(0, 100, Float.MAX_VALUE, 20, 30, 40, radii);
        assertArrayEquals(new float[4], radii, EPSILON);
        UiCornerFit.normalizeCircular(100, 100, Float.MAX_VALUE, Float.MAX_VALUE, 0, 0, radii);
        assertArrayEquals(new float[]{50, 50, 0, 0}, radii, EPSILON);
        assertEquals(0, UiBoxPathBuilder.write(UiBoxShape.rounded(Double.NaN, 0, 100, 100, 5), new double[64], 32));
    }
}
