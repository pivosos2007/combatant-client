/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.draw.impl.UiShaderMaterialRecords;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiMaterialOperations;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.UiFillRule;
import combatant.client.render.engine.ui.geometry.UiPointSequence;
import combatant.client.render.engine.ui.geometry.impl.UiMultiContour;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import combatant.client.render.engine.ui.geometry.impl.UiCompoundSdf;
import combatant.client.render.engine.ui.geometry.impl.UiEllipse;
import combatant.client.render.engine.ui.geometry.UiRect;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

final class UiShaderMaterialSpecTest {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("combatant", "material/shader/tint-band");
    private static final Identifier SHADER = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/tint_band.glsl");
    private static final UiMaterialRegistry.Key<UiShaderMaterialSpec> KEY = new UiMaterialRegistry.Key<>(ID, UiShaderMaterialSpec.class);

    @Test void builtinIsAnOrdinaryTypedDefinitionAndProducesImmutableWords() {
        var registry = UiMaterialCatalog.registry();
        var original = registry.instantiate(KEY, Map.of());
        var changed = original.with(Map.of("intensity", .2f, "tint", 0x7fabcdef, "enabled", false));
        assertEquals(UiMaterialRegistry.Inputs.NONE, changed.requiredInputs());
        assertEquals(.65f, Float.intBitsToFloat(original.value().word(0)));
        assertEquals(.2f, Float.intBitsToFloat(changed.value().word(0)));
        assertEquals(0x7fabcdef, changed.value().word(1));
        assertEquals(0, changed.value().word(2));
        assertSame(original.value().fragmentVariant(1, true), changed.value().fragmentVariant(1, true));
        assertThrows(IllegalArgumentException.class, () -> original.with(Map.of("intensity", 1.01f)));
        assertThrows(IllegalArgumentException.class, () -> original.with(Map.of("intensity", 1)));
        assertThrows(IllegalArgumentException.class, () -> original.with(Map.of("unknown", true)));
    }

    @Test void exactTableAbiAndPreflightBeforeWriting() {
        var mat = UiMaterialCatalog.registry().instantiate(KEY, Map.of()).value();
        int bytes = UiShaderMaterialRecords.byteSize(mat);
        assertEquals(20, bytes);
        ByteBuffer out = ByteBuffer.allocate(bytes + 4).order(ByteOrder.LITTLE_ENDIAN);
        out.position(4);
        UiShaderMaterialRecords.write(mat, out);
        assertEquals(bytes + 4, out.position());
        assertEquals(1, out.getInt(4));
        assertEquals(3, out.getInt(8));
        assertEquals(.65f, out.getFloat(12));
        assertEquals(0xff99bbff, out.getInt(16));
        assertEquals(1, out.getInt(20));
        ByteBuffer shortBuffer = ByteBuffer.allocate(bytes - 1).order(ByteOrder.LITTLE_ENDIAN);
        assertThrows(IllegalArgumentException.class, () -> UiShaderMaterialRecords.write(mat, shortBuffer));
        assertEquals(0, shortBuffer.position());
    }

    @Test void schemaNeedsNoMaterialSpecificReaderOrFactoryRegistration() {
        var params = new ArrayList<UiShaderMaterialSpec.Parameter>();
        params.add(new UiShaderMaterialSpec.Toggle("flag", true));
        var definition = UiShaderMaterialSpec.definition(ID, SHADER, params);
        params.clear();
        assertEquals(1, definition.instantiate(Map.of()).value().wordCount());
        assertEquals(0, definition.instantiate(Map.of("flag", false)).value().word(0));
        assertThrows(IllegalArgumentException.class, () -> UiShaderMaterialSpec.definition(ID, SHADER,
                List.of(new UiShaderMaterialSpec.Toggle("flag", true), new UiShaderMaterialSpec.Color("flag", -1))));
    }

    @Test void multiContourUsesExistingMaterialTargetAndPaintContract() {
        var instance = UiMaterialCatalog.registry().instantiate(KEY, Map.of());
        var outer = new UiPointSequence(new double[]{0, 0, 20, 0, 20, 20, 0, 20}, 4);
        var hole = new UiPointSequence(new double[]{5, 5, 5, 15, 15, 15, 15, 5}, 4);
        var geometry = new UiMultiContour(List.of(outer, hole), UiFillRule.NON_ZERO);
        for (var paint : List.of(UiPaint.solid(-1), UiPaint.linear(-1, 0xff000000, 30f, 2f))) {
            assertNull(UiMaterialEncoder.rejection(geometry, paint, instance.value()));
            var operation = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                    UiMaterialComponent.material(geometry, paint, instance));
            assertSame(geometry, operation.geometry());
            assertSame(paint, operation.paint());
            assertSame(instance.value(), operation.material());
        }
    }

    @Test void strokedPathUsesExistingMaterialTargetAndOperation() {
        var instance = UiMaterialCatalog.registry().instantiate(KEY, Map.of());
        var path = UiShape.polyline(new double[]{0, 0, 20, 0}, 2, false);
        var stroke = UiStroke.of(4);
        var paint = UiPaint.linear(-1, 0xff000000, 0f, 0f);
        var operation = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                UiMaterialComponent.stroke(path, stroke, paint, instance));
        var geometry = assertInstanceOf(combatant.client.render.engine.ui.geometry.impl.UiStrokedPath.class, operation.geometry());
        assertSame(path, geometry.source());
        assertSame(stroke, geometry.stroke());
        assertSame(instance.value(), operation.material());
        assertNull(UiMaterialEncoder.rejection(geometry, paint, instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(path, paint, instance.value()));
    }

    @Test void actualMaterialOperationAdmitsBoxAndConvexPolygonButRejectsUnsupportedPaint() {
        var instance = UiMaterialCatalog.registry().instantiate(KEY, Map.of());
        var box = UiShape.roundedRect(0, 0, 100, 50, 8);
        var triangle = UiPrimitive.builder(0, 0, 50, 50).customConvex(0, 0, 1, 0, .5, 1).build();
        var solid = UiPaint.solid(-1);
        assertNull(UiMaterialEncoder.rejection(box, solid, instance.value()));
        assertNull(UiMaterialEncoder.rejection(triangle, solid, instance.value()));
        assertNull(UiMaterialEncoder.rejection(UiShape.circle(0, 0, 10), solid, instance.value()));
        assertNull(UiMaterialEncoder.rejection(new UiEllipse(0, 0, 10, 5), solid, instance.value()));
        for (var shape : List.of(box, triangle, UiBoxShape.chamfered(0, 0, 100, 50, 8),
                UiBoxShape.squircle(0, 0, 100, 50, 4))) {
            for (var paint : List.of(solid, UiPaint.linear(-1, 0xff000000, 37, 5),
                    UiPaint.corners(0x80ffffff, 0xff334455, 0x11223344, 0x00010203))) {
                assertNull(UiMaterialEncoder.rejection(shape, paint, instance.value()));
                var op = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                        UiMaterialComponent.material(shape, paint, instance));
                assertSame(paint, op.paint());
                assertSame(shape, op.geometry());
            }
        }
        assertNotNull(UiMaterialEncoder.rejection(box, UiPaint.linear(-1, 0, Float.NaN, 0), instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(triangle, UiPaint.linear(-1, 0, 0, Float.POSITIVE_INFINITY), instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(box, new UiPaint(UiPaintKind.TEXTURE, 0, 0, 0, 0, 0, 0), instance.value()));
        var stops = UiGradientStops.of(new float[]{0f, .4f, 1f},
                new int[]{0xffff0000, 0x8000ff00, 0xff0000ff}, UiGradientStops.Spread.PAD,
                UiGradientStops.Interpolation.PREMULTIPLIED_LINEAR_SRGB);
        for (UiGradient.Domain domain : List.of(new UiGradient.Linear(32f, 4f),
                new UiGradient.Radial(.5f, .5f, .5f, .7f), new UiGradient.Conic(.5f, .5f, 45f))) {
            var paint = UiPaint.gradient(new UiGradient(domain, stops));
            assertNull(UiMaterialEncoder.rejection(box, paint, instance.value()));
            assertNull(UiMaterialEncoder.rejection(triangle, paint, instance.value()));
            assertNull(UiMaterialEncoder.rejection(UiBoxShape.chamfered(0, 0, 100, 50, 8), paint, instance.value()));
            assertNull(UiMaterialEncoder.rejection(UiBoxShape.squircle(0, 0, 100, 50, 4), paint, instance.value()));
            var composed = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                    UiMaterialComponent.material(box, paint, instance));
            assertSame(paint, composed.paint());
            assertSame(instance.value(), composed.material());
        }
        UiRect first = UiRect.of(0, 0, 40, 30), second = UiRect.of(30, 10, 30, 20);
        for (var field : List.of(UiShape.circle(10, 20, 6), new UiEllipse(12, 21, 7, 4),
                UiCompoundSdf.islandBlob(5, UiCompoundSdf.circle(10, 20, 6), UiCompoundSdf.circle(19, 20, 8)),
                UiCompoundSdf.smoothBoxUnion(first, 4, second, 6, 3),
                UiCompoundSdf.smoothSquircleUnion(first, 4, second, 6, 3))) {
            for (var paint : List.of(solid, UiPaint.linear(-1, 0xff000000, 37, 5),
                    UiPaint.corners(-1, 0xff123456, 0xff654321, 0xff000000),
                    UiPaint.gradient(new UiGradient(new UiGradient.Radial(.5f, .5f, .5f, .5f), stops)))) {
                assertNull(UiMaterialEncoder.rejection(field, paint, instance.value()));
                var op = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                        UiMaterialComponent.material(field, paint, instance));
                assertSame(field, op.geometry());
                assertSame(paint, op.paint());
            }
        }
        var closedSpline = UiShape.spline(new double[]{0, 0, 60, 0, 60, 40, 0, 40}, 4, true);
        var openSpline = UiShape.spline(new double[]{0, 0, 60, 0, 60, 40, 0, 40}, 4, false);
        assertNull(UiMaterialEncoder.rejection(closedSpline, solid, instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(openSpline, solid, instance.value()));
        var filledCurve = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                UiMaterialComponent.material(closedSpline, solid, instance));
        assertSame(closedSpline, filledCurve.geometry());
        var concave = UiShape.polyline(new double[]{0, 0, 20, 0, 20, 10, 10, 10, 10, 20, 0, 20}, 6, true);
        assertNull(UiMaterialEncoder.rejection(concave, solid, instance.value()));
        assertNull(UiMaterialEncoder.rejection(concave,
                UiPaint.gradient(new UiGradient(new UiGradient.Linear(32f, 4f), stops)), instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(UiShape.polyline(new double[]{0, 0, 20, 0, 10, 20}, 3, false), solid, instance.value()));
        assertNotNull(UiMaterialEncoder.rejection(UiShape.polyline(new double[]{0, 0, 20, 20, 0, 20, 20, 0}, 4, true), solid, instance.value()));
        var operation = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                UiMaterialComponent.material(box, solid, instance));
        assertSame(box, operation.geometry());
        assertSame(instance.value(), operation.material());
    }
}
