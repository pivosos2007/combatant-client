/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiCornerSpec;
import combatant.client.render.engine.ui.geometry.impl.UiBoxPathBuilder;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiPolyline;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static combatant.client.render.engine.renderer.ui.clip.UiClipRecords.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiCornerClipFitTest {
    private static final float EPSILON = 0.0001f;

    @Test
    void clipRecordUsesResolvedCircularRadiiWithoutQuadrantClamp() {
        var box = UiBoxShape.rect(0, 0, 100, 100)
                .corners(UiCornerSpec.rounded(120), UiCornerSpec.rounded(30),
                        UiCornerSpec.rounded(20), UiCornerSpec.rounded(10)).build();
        var clip = new UiClipStack().push(box);
        assertNotNull(clip);
        assertSame(box, clip.primitives().getFirst());
        ByteBuffer data = ByteBuffer.allocate(byteSize(clip.primitives())).order(ByteOrder.LITTLE_ENDIAN);
        write(clip.primitives(), data);
        assertEquals(1f, get(data, 0, KIND));
        assertEquals(80f, get(data, 0, PARAMS0), EPSILON);
        assertEquals(20f, get(data, 0, PARAMS0 + 1), EPSILON);
        assertEquals(box.bottomRight().radiusX(), get(data, 0, PARAMS0 + 2), EPSILON);
        assertEquals(box.bottomLeft().radiusX(), get(data, 0, PARAMS0 + 3), EPSILON);
    }

    @Test
    void chamferClipRecordSharesBothFittedAxes() {
        var box = UiBoxShape.rect(0, 0, 80, 100)
                .corners(UiCornerSpec.chamfered(60, 20), UiCornerSpec.chamfered(40, 10),
                        UiCornerSpec.chamfered(15, 20), UiCornerSpec.chamfered(5, 10)).build();
        var clip = new UiClipStack().push(box);
        assertNotNull(clip);
        assertSame(box, clip.primitives().getFirst());
        ByteBuffer data = ByteBuffer.allocate(byteSize(clip.primitives())).order(ByteOrder.LITTLE_ENDIAN);
        write(clip.primitives(), data);
        assertEquals(2f, get(data, 0, KIND));
        for (int i = 0; i < 4; i++) {
            assertEquals(box.corner(i).cutX(), get(data, 0, PARAMS0 + i), EPSILON);
            assertEquals(box.corner(i).cutY(), get(data, 0, PARAMS1 + i), EPSILON);
        }
        assertEquals(48f, get(data, 0, PARAMS0), EPSILON);
        assertEquals(16f, get(data, 0, PARAMS1), EPSILON);
    }

    @Test
    void ellipticalFallbackUsesSameResolvedBoundaryAsBoxPath() {
        var box = UiBoxShape.rect(0, 0, 100, 50)
                .corners(UiCornerSpec.rounded(80, 20), UiCornerSpec.rounded(80, 10),
                        UiCornerSpec.rounded(40, 30), UiCornerSpec.rounded(20, 20)).build();
        var clip = new UiClipStack().push(box);
        assertNotNull(clip);
        UiPolyline polygon = assertInstanceOf(UiPolyline.class, clip.primitives().getFirst());
        double[] contour = new double[256];
        int count = UiBoxPathBuilder.write(box, contour, 128);
        if (count > 1 && Math.abs(contour[(count - 1) * 2] - contour[0]) < EPSILON
                && Math.abs(contour[(count - 1) * 2 + 1] - contour[1]) < EPSILON) count--;
        assertEquals(count, polygon.coordinates().size());
        for (int i = 0; i < count; i++) {
            assertEquals(contour[i * 2], polygon.coordinates().x(i), EPSILON);
            assertEquals(contour[i * 2 + 1], polygon.coordinates().y(i), EPSILON);
        }
    }
}
