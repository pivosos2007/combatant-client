/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptMaterialTypedAuthoringTest {
    private record Typed(int mode, UiMaterialContract.Vector3 axis, UiMaterialContract.Vector2 offset,
                         UiMaterialContract.Vector4 bounds) { }

    private static String library() throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptMaterialTypedAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/materials.js"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiMaterialContract.Admission<Typed> admission() {
        var definition = new UiMaterialContract.Definition<>(
                new UiMaterialContract.Key<>(Identifier.parse("test:material/typed"), Typed.class),
                new Typed(0, new UiMaterialContract.Vector3(0f, .5f, 1f),
                        new UiMaterialContract.Vector2(0, 0), new UiMaterialContract.Vector4(0, 0, 0, 0)),
                List.of(
                        UiMaterialContract.Parameter.writableInt("mode", UiMaterialContract.Unit.VALUE, -2, 3, Typed::mode),
                        UiMaterialContract.Parameter.writableVector3("axis", UiMaterialContract.Unit.SCALAR, 0, 1, Typed::axis),
                        UiMaterialContract.Parameter.writableVector2("offset", UiMaterialContract.Unit.LOGICAL_PX, -8, 8, Typed::offset),
                        UiMaterialContract.Parameter.writableVector4("bounds", UiMaterialContract.Unit.SCALAR, 0, 1, Typed::bounds)),
                value -> UiMaterialContract.Inputs.NONE,
                (base, values) -> new Typed(values.integer("mode"), values.vector3("axis"),
                        values.vector2("offset"), values.vector4("bounds")));
        return new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/material-typed-authoring.js");
        return UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/materials.js"), library(), entry, """
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  const family = materials.define(ctx.props.material);
                  const overrides = family.overrides({ mode: ctx.props.mode, axis: ctx.props.axis,
                    offset: [-8, 8], bounds: [1, 0, 1, 0] });
                  const range = family.metadata.parameters[0].range;
                  if (!Object.isFrozen(range) || range[0] !== -2 || range[1] !== 3) throw Error('integer range');
                  if (!Object.isFrozen(overrides) || !Object.isFrozen(overrides.axis)) throw Error('mutable overrides');
                  if (!Object.isFrozen(family.metadata.parameters[1].defaultValue)
                      || family.metadata.parameters[1].defaultValue[1] !== 0.5) throw Error('mutable metadata');
                  return ui.box({ key: 'box', style: { width: 100, height: 40 },
                    meta: { overrides, defaultValue: family.metadata.parameters[1].defaultValue } });
                }
                """), entry);
    }

    @Test void nativeMetadataCrossesAuthoringHelpersAndJavetBackToNativeDecoder() throws Exception {
        var module = module();
        var admission = admission();
        var props = UiProps.fromDetachedSnapshot(Map.of(
                "material", UiScriptMaterialMetadata.describe(admission), "mode", -2, "axis", List.of(0, 0.5, 1)));
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, props));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var overrides = (Map<?, ?>) result.root().metadata().get("overrides");
            assertEquals(-2, ((Number) overrides.get("mode")).intValue());
            var axis = (List<?>) overrides.get("axis");
            assertEquals(3, axis.size());
            assertEquals(0d, ((Number) axis.get(0)).doubleValue());
            assertEquals(0.5d, ((Number) axis.get(1)).doubleValue());
            assertEquals(1d, ((Number) axis.get(2)).doubleValue());
            var defaultValue = (List<?>) result.root().metadata().get("defaultValue");
            assertEquals(0.5d, ((Number) defaultValue.get(1)).doubleValue());

            var nativeInstance = UiScriptMaterials.instantiate(admission, overrides);
            assertEquals(new Typed(-2, new UiMaterialContract.Vector3(0f, .5f, 1f),
                    new UiMaterialContract.Vector2(-8, 8), new UiMaterialContract.Vector4(1, 0, 1, 0)), nativeInstance.value());
        }
    }

    @Test void sharedRejectionsFailInJavascriptBeforeReturningOverrides() throws Exception {
        var module = module();
        var admission = admission();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (var patch : List.of(
                    Map.<String, Object>of("mode", 1.5, "axis", List.of(0, 0.5, 1)),
                    Map.<String, Object>of("mode", 4, "axis", List.of(0, 0.5, 1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 0.5, 1.1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 0.5)))) {
                var props = UiProps.fromDetachedSnapshot(Map.of(
                        "material", UiScriptMaterialMetadata.describe(admission), "mode", patch.get("mode"), "axis", patch.get("axis")));
                var result = instance.renderTracked(module,
                        new UiScriptRenderContext(1, 0, 0, 100, 40, props));
                assertFalse(result.success(), () -> "expected rejection for " + patch);
            }
        }
    }
}
