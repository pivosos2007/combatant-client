/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialContract.Vector2;
import combatant.client.render.engine.ui.material.UiMaterialContract.Vector3;
import combatant.client.render.engine.ui.material.UiMaterialContract.Vector4;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static combatant.client.render.engine.ui.material.UiMaterialContract.Unit.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiScriptMaterialTypedParametersTest {
    private static final Identifier ID = Identifier.parse("test:material/typed-parameters");

    private record Values(int mode, Vector2 offset, Vector3 axis, Vector4 bounds,
                          int fixed, Vector3 fixedVector) { }

    private static UiMaterialContract.Definition<Values> definition() {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(ID, Values.class),
                new Values(-2, new Vector2(-8f, 8f), new Vector3(0f, .5f, 1f),
                        new Vector4(0f, 0f, 0f, 1f), 7, new Vector3(0f, 0f, 0f)),
                List.of(
                        UiMaterialContract.Parameter.writableInt("mode", VALUE, -2, 3, Values::mode),
                        UiMaterialContract.Parameter.writableVector2("offset", LOGICAL_PX, -8f, 8f, Values::offset),
                        UiMaterialContract.Parameter.writableVector3("axis", SCALAR, 0f, 1f, Values::axis),
                        UiMaterialContract.Parameter.writableVector4("bounds", SCALAR, 0f, 1f, Values::bounds),
                        UiMaterialContract.Parameter.integer("fixed", VALUE, Values::fixed),
                        UiMaterialContract.Parameter.value("fixedVector", Vector3.class, SCALAR, Values::fixedVector)),
                value -> UiMaterialContract.Inputs.NONE,
                (base, values) -> new Values(values.integer("mode"), values.vector2("offset"),
                        values.vector3("axis"), values.vector4("bounds"), base.fixed(), base.fixedVector()));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parameters(Map<String, Object> metadata) {
        return (List<Map<String, Object>>) metadata.get("parameters");
    }

    @Test void metadataPublishesImmutableIntRangeAndDetachedVectorArrays() {
        var definition = definition();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var parameters = parameters(metadata);
        assertEquals(List.of("mode", "offset", "axis", "bounds"),
                parameters.stream().map(parameter -> parameter.get("name")).toList());
        assertEquals(List.of("int", "vec2", "vec3", "vec4"),
                parameters.stream().map(parameter -> parameter.get("kind")).toList());
        var mode = parameters.get(0);
        assertEquals(-2, mode.get("defaultValue"));
        assertNull(mode.get("range"));
        assertTrue(mode.containsKey("range"));
        assertEquals(List.of(-2, 3), mode.get("intRange"));
        assertEquals("VALUE", mode.get("unit"));
        var offset = parameters.get(1);
        assertEquals(List.of(-8f, 8f), offset.get("defaultValue"));
        assertEquals(List.of(-8f, 8f), offset.get("range"));
        assertFalse(offset.containsKey("intRange"));
        var axis = parameters.get(2);
        assertEquals(List.of(0f, .5f, 1f), axis.get("defaultValue"));
        assertEquals(List.of(0f, 1f), axis.get("range"));
        assertInstanceOf(List.class, axis.get("defaultValue"));
        assertEquals(3, ((List<?>) axis.get("defaultValue")).size());
        var bounds = parameters.get(3);
        assertEquals(List.of(0f, 0f, 0f, 1f), bounds.get("defaultValue"));
        assertEquals(4, ((List<?>) bounds.get("defaultValue")).size());
        assertThrows(UnsupportedOperationException.class,
                () -> ((List<?>) axis.get("defaultValue")).clear());
        assertThrows(UnsupportedOperationException.class, () -> parameters.clear());
        assertThrows(UnsupportedOperationException.class, () -> axis.put("name", "foreign"));
        assertEquals(definition.key().id().toString(), metadata.get("id"));
    }

    @Test void sharedMatrixAcceptsBoundariesEmptyAndAbsentAndRejectsInvalidTypedOverrides() {
        var definition = definition();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        assertSame(definition.defaults(), UiScriptMaterials.instantiate(admission, Map.of()).value());
        var absent = UiScriptMaterials.instantiate(admission, Map.of("mode", -2));
        assertEquals(new Values(-2, new Vector2(-8f, 8f), new Vector3(0f, .5f, 1f),
                new Vector4(0f, 0f, 0f, 1f), 7, new Vector3(0f, 0f, 0f)), absent.value());
        var valid = UiScriptMaterials.instantiate(admission, Map.of(
                "mode", -2,
                "offset", List.of(-8d, 8d),
                "axis", List.of(0, .5d, 1),
                "bounds", List.of(0, 0d, 0, 1d)));
        assertEquals(new Values(-2, new Vector2(-8f, 8f), new Vector3(0f, .5f, 1f),
                new Vector4(0f, 0f, 0f, 1f), 7, new Vector3(0f, 0f, 0f)), valid.value());
        var boundary = UiScriptMaterials.instantiate(admission, Map.of(
                "mode", 3,
                "offset", List.of(8, -8),
                "axis", List.of(1, 1, 1),
                "bounds", List.of(1, 1, 1, 1)));
        assertEquals(3, boundary.value().mode());
        assertEquals(new Vector2(8f, -8f), boundary.value().offset());
        assertEquals(new Vector3(1f, 1f, 1f), boundary.value().axis());
        assertEquals(new Vector4(1f, 1f, 1f, 1f), boundary.value().bounds());

        List<Map<String, Object>> invalid = new ArrayList<>();
        invalid.add(Map.of("mode", 1.5d));
        invalid.add(Map.of("mode", 4));
        invalid.add(Map.of("mode", -3));
        invalid.add(Map.of("mode", Long.MAX_VALUE));
        invalid.add(Map.of("mode", -0.0d));
        invalid.add(Map.of("mode", true));
        invalid.add(Map.of("mode", List.of(1)));
        invalid.add(Map.of("mode", 1d, "axis", List.of(0, 0.5)));
        invalid.add(Map.of("axis", List.of(0, 0.5, 1, 2)));
        invalid.add(Map.of("axis", List.of(0, 0.5)));
        invalid.add(Map.of("axis", List.of(0, 1.25, 0)));
        invalid.add(Map.of("axis", List.of(0, -0.25, 0)));
        invalid.add(Map.of("axis", List.of(0, Double.NaN, 0)));
        invalid.add(Map.of("axis", List.of(0, Double.POSITIVE_INFINITY, 0)));
        invalid.add(Map.of("axis", List.of(0, "0.5", 0)));
        invalid.add(Map.of("axis", 0.5d));
        invalid.add(Map.of("offset", List.of(0, 0, 0)));
        invalid.add(Map.of("offset", List.of(9, 0)));
        invalid.add(Map.of("bounds", List.of(0, 0, 0)));
        invalid.add(Map.of("bounds", List.of(0, 0, 0, 1.5)));
        invalid.add(Map.of("fixed", 1));
        invalid.add(Map.of("fixedVector", List.of(0, 0, 0)));
        invalid.add(Map.of("unknown", 1));
        for (var overrides : invalid) {
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, overrides),
                    () -> "Expected rejection for " + overrides);
        }
        var nonStringKey = new java.util.HashMap<Object, Object>();
        nonStringKey.put(1, true);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, nonStringKey));
        var nullValue = new java.util.HashMap<String, Object>();
        nullValue.put("mode", null);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, nullValue));
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, null));
    }

    @Test void javetRoundTripDecodesIntAndVectorsAndRejectsInvalidProposals() throws Exception {
        var definition = definition();
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var entry = UiScriptModuleId.of("combatant:test/typed-material-overrides.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                const scenarios = {
                  valid: {mode:-2, offset:[-8,8], axis:[0,0.5,1], bounds:[0,0,0,1]},
                  boundary: {mode:3, offset:[8,-8], axis:[1,1,1], bounds:[1,1,1,1]},
                  absent: {mode:-2},
                  empty: {},
                  badInt: {mode:1.5},
                  badRange: {axis:[0,0.5,1.25]},
                  badLength: {axis:[0,0.5]},
                  readOnly: {fixed:1}
                };
                export function render(ctx) {
                  const overrides = scenarios[ctx.props.scenario] ?? {};
                  return ui.box({key:'box',style:{width:100,height:40},meta:{overrides}});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            Map<String, Object> expected = new java.util.LinkedHashMap<>();
            expected.put("valid", new Values(-2, new Vector2(-8f, 8f), new Vector3(0f, .5f, 1f),
                    new Vector4(0f, 0f, 0f, 1f), 7, new Vector3(0f, 0f, 0f)));
            expected.put("boundary", new Values(3, new Vector2(8f, -8f), new Vector3(1f, 1f, 1f),
                    new Vector4(1f, 1f, 1f, 1f), 7, new Vector3(0f, 0f, 0f)));
            expected.put("absent", definition.defaults());
            expected.put("empty", definition.defaults());
            for (var scenario : expected.keySet()) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                        new UiProps(Map.of("scenario", scenario, "material", metadata))));
                assertTrue(result.success(), () -> scenario + ": " + result.error());
                var overrides = Objects.requireNonNull(result.root().metadata().get("overrides"));
                assertEquals(expected.get(scenario), UiScriptMaterials.instantiate(admission, overrides).value());
            }
            for (var scenario : List.of("badInt", "badRange", "badLength", "readOnly")) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(2, 0, 0, 100, 40,
                        new UiProps(Map.of("scenario", scenario, "material", metadata))));
                assertTrue(result.success(), () -> scenario + ": " + result.error());
                var overrides = Objects.requireNonNull(result.root().metadata().get("overrides"));
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptMaterials.instantiate(admission, overrides), scenario);
            }
        }
    }
}
