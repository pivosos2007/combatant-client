/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.renderer.ui.primitive.UiPaintComponent;
import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiStrokeAlignment;
import combatant.client.render.engine.ui.geometry.impl.UiAnalyticOutline;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiMultiContour;
import combatant.client.render.engine.ui.geometry.impl.UiStrokedPath;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiMaterialRegistry;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

final class UiSharedCoverageTest {
    @Test void plainAndShaderPaintAdmitTheSameExtendedCoverage() {
        var paint = UiPaint.linear(-1, 0xff000000, 30f, 4f);
        var material = UiMaterialCatalog.registry().instantiate(
                new UiMaterialRegistry.Key<>(Identifier.fromNamespaceAndPath("combatant", "material/shader/tint-band"),
                        UiShaderMaterialSpec.class), Map.of()).value();
        var outer = new UiPointSequence(new double[]{0,0,20,0,20,20,0,20}, 4);
        var inner = new UiPointSequence(new double[]{5,5,5,15,15,15,15,5}, 4);
        var multi = new UiMultiContour(List.of(outer, inner), UiFillRule.NON_ZERO);
        var spline = UiShape.spline(new double[]{0,0,20,0,20,20,0,20}, 4, true);
        var path = UiShape.polyline(new double[]{0,0,20,0}, 2, false);
        var stroke = new UiStrokedPath(path, UiStroke.of(3).withDash(0, 3, 2));
        var outline = new UiAnalyticOutline(UiShape.roundedRect(0,0,20,20,3), 2, UiStrokeAlignment.OUTSIDE);
        for (var geometry : List.<UiShape>of(multi, spline, stroke, outline)) {
            assertNull(UiCoverageEncoder.rejection(geometry, paint));
            assertNull(UiMaterialEncoder.rejection(geometry, paint, material));
            var operation = assertInstanceOf(UiPaintComponent.PaintOperation.class,
                    UiPaintComponent.paint(geometry, paint));
            assertSame(geometry, operation.geometry());
            assertSame(paint, operation.paint());
        }
        assertNotNull(UiCoverageEncoder.rejection(path, paint));
        assertNotNull(UiCoverageEncoder.rejection(null, paint));
    }

    @Test void outlineCoreBoundsAndPaintReferenceStayIndependent() {
        var source = UiShape.roundedRect(10,20,100,40,4);
        var inside = new UiAnalyticOutline(source, 6, UiStrokeAlignment.INSIDE);
        var center = new UiAnalyticOutline(source, 6, UiStrokeAlignment.CENTER);
        var outside = new UiAnalyticOutline(source, 6, UiStrokeAlignment.OUTSIDE);
        assertEquals(source.bounds(), inside.bounds());
        assertEquals(UiRect.of(7,17,106,46), center.bounds());
        assertEquals(UiRect.of(4,14,112,52), outside.bounds());
        assertSame(source, outside.source());
        assertEquals(6f, outside.thickness());
        assertThrows(IllegalArgumentException.class,
                () -> new UiAnalyticOutline(source, Double.NaN, UiStrokeAlignment.OUTSIDE));
        assertThrows(IllegalArgumentException.class,
                () -> new UiAnalyticOutline(UiBoxShape.squircle(0,0,20,20), 2, UiStrokeAlignment.OUTSIDE));
    }
}
