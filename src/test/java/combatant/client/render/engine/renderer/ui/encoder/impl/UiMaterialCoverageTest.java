/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.encoder.impl;

import combatant.client.render.engine.ui.geometry.UiConvexCoverage;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialCoverageTest {
    private static final UiPaint PAINT = UiPaint.solid(0xff112233);
    private static final UiSurfaceMaterialSpec MATERIAL = UiSurfaceMaterialSpec.GRAPHITE;

    private record Triangle(UiRect bounds) implements UiConvexCoverage {
        @Override public boolean providesConvexCoverage() { return true; }
        @Override public int pointCount() { return 3; }
        @Override public float localX(int i) { return i == 1 ? bounds.width() : 0f; }
        @Override public float localY(int i) { return i == 2 ? bounds.height() : 0f; }
    }

    @Test void newGeometryProvidesCoverageWithoutMaterialRegistration() {
        var triangle = new Triangle(UiRect.of(10, 20, 100, 50));
        assertNull(UiMaterialEncoder.rejection(triangle, PAINT, MATERIAL));
        float[] payload = new float[16];
        java.util.Arrays.fill(payload, -1f);
        UiPolygonLowering.writeVertices(triangle, payload);
        assertArrayEquals(new float[]{0, 0, 100, 0, 0, 50, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, payload);
    }

    @Test void circularBoxUsesCanonicalResolvedRadii() {
        var box = UiShape.roundedRect(3, 5, 100, 50, 80, 10, 10, 10);
        assertNull(UiMaterialEncoder.rejection(box, PAINT, MATERIAL));
        assertEquals(box.topLeft().radiusX(), box.cornerRadius(0));
        assertTrue(box.hasRoundedCorners());
        float[] payload = new float[16];
        UiPolygonLowering.writeVertices(box, payload);
        assertArrayEquals(new float[]{0, 0, 100, 0, 100, 50, 0, 50, 0, 0, 0, 0, 0, 0, 0, 0}, payload);
        assertNotNull(UiMaterialEncoder.rejection(box, PAINT, UiHoneycombMaterialSpec.HEX_PATH));
    }

    @Test void unsupportedCoverageIsExplicitBeforeEncoding() {
        assertNotNull(UiMaterialEncoder.rejection(UiShape.circle(0, 0, 10), PAINT, MATERIAL));
        assertNotNull(UiMaterialEncoder.rejection(UiShape.chamferedRect(0, 0, 20, 20, 2, 2, 2, 2), PAINT, MATERIAL));
        assertNull(UiMaterialEncoder.rejection(UiShape.roundedRect(0, 0, 20, 20, 4), PAINT,
                UiHoneycombMaterialSpec.HEX_PATH));
        assertNull(UiMaterialEncoder.rejection(UiPrimitive.builder(0, 0, 20, 20).build(), PAINT, MATERIAL));
    }

    private record Custom() implements UiMaterialSpec.Content {}

    @Test void customTargetAdmissionIsRegisteredWithItsLowerer() {
        Object owner = new Object();
        Custom material = new Custom();
        UiMaterialEncoder.registerLowerer(owner, Custom.class,
                (geometry, paint, value) -> geometry instanceof Triangle ? null : "Triangle coverage required",
                (context, geometry, paint, value) -> fail("Admission query must not invoke a lowerer"));
        try {
            assertNull(UiMaterialEncoder.rejection(new Triangle(UiRect.of(0, 0, 10, 10)), PAINT, material));
            assertEquals("Triangle coverage required", UiMaterialEncoder.rejection(UiShape.rect(0, 0, 10, 10), PAINT, material));
        } finally {
            assertEquals(1, UiMaterialEncoder.unregisterLowerers(owner));
        }
        assertNotNull(UiMaterialEncoder.rejection(new Triangle(UiRect.of(0, 0, 10, 10)), PAINT, material));
    }
}
