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

    @Test void builtinIsAnOrdinaryTypedDefinitionAndProducesImmutableWords() {
        var original = UiTintBandMaterial.DEFINITION.instantiate(Map.of());
        var changed = original.with(Map.of("intensity", .2f, "tint", 0x7fabcdef, "enabled", false));
        assertEquals(UiMaterialContract.Inputs.NONE, changed.requiredInputs());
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
        var mat = UiTintBandMaterial.DEFINITION.instantiate(Map.of()).value();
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
        var instance = UiTintBandMaterial.DEFINITION.instantiate(Map.of());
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
        var instance = UiTintBandMaterial.DEFINITION.instantiate(Map.of());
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
        var instance = UiTintBandMaterial.DEFINITION.instantiate(Map.of());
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

    @Test void intAndVectorParametersPackContiguouslyAndValidateRanges() {
        var params = new ArrayList<UiShaderMaterialSpec.Parameter>();
        params.add(new UiShaderMaterialSpec.Scalar("gain", UiMaterialContract.Unit.FRACTION, 0f, 1f, .25f));
        params.add(new UiShaderMaterialSpec.Int("mode", UiMaterialContract.Unit.VALUE, 0, 3, 2));
        params.add(new UiShaderMaterialSpec.Toggle("enabled", true));
        params.add(new UiShaderMaterialSpec.Vector2("offset", UiMaterialContract.Unit.LOGICAL_PX, -8f, 8f,
                new UiMaterialContract.Vector2(.5f, -1.5f)));
        params.add(new UiShaderMaterialSpec.Color("tint", 0x7f112233));
        params.add(new UiShaderMaterialSpec.Vector3("axis", UiMaterialContract.Unit.SCALAR, -1f, 1f,
                new UiMaterialContract.Vector3(0f, 1f, 0f)));
        params.add(new UiShaderMaterialSpec.Vector4("bounds", UiMaterialContract.Unit.SCALAR, 0f, 1f,
                new UiMaterialContract.Vector4(.1f, .2f, .3f, .4f)));
        var definition = UiShaderMaterialSpec.definition(ID, SHADER, params);
        params.clear();

        var defaultInstance = definition.instantiate(Map.of());
        var defaults = defaultInstance.value();
        assertEquals(13, defaults.wordCount());
        assertEquals(Float.floatToRawIntBits(.25f), defaults.word(0));
        assertEquals(2, defaults.word(1));
        assertEquals(1, defaults.word(2));
        assertEquals(Float.floatToRawIntBits(.5f), defaults.word(3));
        assertEquals(Float.floatToRawIntBits(-1.5f), defaults.word(4));
        assertEquals(0x7f112233, defaults.word(5));
        assertEquals(Float.floatToRawIntBits(1f), defaults.word(7));
        assertEquals(Float.floatToRawIntBits(.4f), defaults.word(12));
        assertEquals(new UiMaterialContract.Vector2(.5f, -1.5f),
                definition.parameters().get(3).value(defaults));

        var changed = defaultInstance.with(Map.of(
                "gain", .75f, "mode", 1, "enabled", false,
                "offset", new UiMaterialContract.Vector2(3f, -4f), "tint", 0xff445566,
                "axis", new UiMaterialContract.Vector3(1f, 0f, -1f),
                "bounds", new UiMaterialContract.Vector4(.4f, .3f, .2f, .1f))).value();
        assertEquals(Float.floatToRawIntBits(.75f), changed.word(0));
        assertEquals(1, changed.word(1));
        assertEquals(0, changed.word(2));
        assertEquals(Float.floatToRawIntBits(3f), changed.word(3));
        assertEquals(Float.floatToRawIntBits(-4f), changed.word(4));
        assertEquals(0xff445566, changed.word(5));
        assertEquals(Float.floatToRawIntBits(-1f), changed.word(8));
        assertEquals(Float.floatToRawIntBits(.4f), changed.word(9));
        assertEquals(Float.floatToRawIntBits(.1f), changed.word(12));
        assertEquals(1, definition.parameters().get(1).value(changed));
        assertEquals(new UiMaterialContract.Vector3(1f, 0f, -1f),
                definition.parameters().get(5).value(changed));

        assertThrows(IllegalArgumentException.class, () -> defaultInstance.with(Map.of("mode", 4)));
        assertThrows(IllegalArgumentException.class, () -> defaultInstance.with(Map.of("offset",
                new UiMaterialContract.Vector2(9f, 0f))));
        assertThrows(IllegalArgumentException.class, () -> defaultInstance.with(Map.of("offset",
                new UiMaterialContract.Vector3(0f, 0f, 0f))));
        assertThrows(IllegalArgumentException.class, () -> new UiShaderMaterialSpec.Vector2(
                "bad", UiMaterialContract.Unit.SCALAR, 0f, 1f, new UiMaterialContract.Vector2(2f, 0f)));
        assertThrows(IllegalArgumentException.class, () -> new UiShaderMaterialSpec.Int(
                "bad", UiMaterialContract.Unit.VALUE, 0, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialContract.Vector4(Float.NaN, 0f, 0f, 0f));

        int bytes = UiShaderMaterialRecords.byteSize(changed);
        assertEquals((2 + 13) * Integer.BYTES, bytes);
        ByteBuffer out = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
        UiShaderMaterialRecords.write(changed, out);
        assertEquals(UiShaderMaterialRecords.VERSION, out.getInt(0));
        assertEquals(13, out.getInt(4));
        assertEquals(.75f, Float.intBitsToFloat(out.getInt(8)));
        assertEquals(1, out.getInt(12));
        assertEquals(0xff445566, out.getInt(8 + 5 * 4));
    }

    @Test void vectorRangeValidationAlsoRejectsOutOfRangeFactoryOutput() {
        record Direction(UiMaterialContract.Vector2 value) {}
        var parameter = UiMaterialContract.Parameter.writableVector2("value",
                UiMaterialContract.Unit.SCALAR, -1f, 1f, Direction::value);
        var key = new UiMaterialContract.Key<>(Identifier.fromNamespaceAndPath("combatant", "material/direction-test"),
                Direction.class);
        var valid = new UiMaterialContract.Definition<>(key, new Direction(new UiMaterialContract.Vector2(0f, 0f)),
                List.of(parameter), value -> UiMaterialContract.Inputs.NONE,
                (base, values) -> new Direction(values.get("value", UiMaterialContract.Vector2.class)));
        assertEquals(new UiMaterialContract.Vector2(.5f, -.5f),
                valid.instantiate(Map.of("value", new UiMaterialContract.Vector2(.5f, -.5f))).value().value());
        assertThrows(IllegalArgumentException.class,
                () -> valid.instantiate(Map.of("value", new UiMaterialContract.Vector2(1.1f, 0f))));
        var invalidFactory = new UiMaterialContract.Definition<>(key,
                new Direction(new UiMaterialContract.Vector2(0f, 0f)), List.of(parameter),
                value -> UiMaterialContract.Inputs.NONE,
                (base, values) -> new Direction(new UiMaterialContract.Vector2(2f, 0f)));
        assertThrows(IllegalArgumentException.class,
                () -> invalidFactory.instantiate(Map.of("value", new UiMaterialContract.Vector2(.5f, 0f))));
    }
}
