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

/** A2 side of the shared A1/A2 typed material fixture: JS helpers through actual Javet transport.
 * Native decoder publication is owned by A1; the combined JS -> Javet -> native assertion runs
 * after integration with the A1 change using the same int [-2, 3] and vec3 [0, 1] inputs. */
final class UiScriptMaterialTypedAuthoringTest {
    private record Typed(int mode, UiMaterialContract.Vector3 axis) { }

    private static String library() throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptMaterialTypedAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/materials.js"))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, Object> metadata() {
        return Map.of(
                "id", "test:typed-material",
                "parameters", List.of(
                        Map.of("name", "mode", "unit", "VALUE", "kind", "int",
                                "defaultValue", -2, "range", List.of(-2, 3)),
                        Map.of("name", "axis", "unit", "SCALAR", "kind", "vec3",
                                "defaultValue", List.of(0, 0.5, 1), "range", List.of(0, 1))),
                "defaultInputs", Map.of("lighting", "NONE", "explicitBackdrop", false,
                        "materialTexture", false));
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/material-typed-authoring.js");
        return UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/materials.js"), library(), entry, """
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  const family = materials.define(ctx.props.material);
                  const overrides = family.overrides({ mode: ctx.props.mode, axis: ctx.props.axis });
                  if (!Object.isFrozen(overrides) || !Object.isFrozen(overrides.axis)) throw Error('mutable overrides');
                  if (overrides.mode !== -2 || overrides.axis[0] !== 0 || overrides.axis[1] !== 0.5
                      || overrides.axis[2] !== 1) throw Error('unexpected decoded values');
                  if (!Object.isFrozen(family.metadata.parameters[1].defaultValue)
                      || family.metadata.parameters[1].defaultValue[1] !== 0.5) throw Error('mutable metadata');
                  return ui.box({ key: 'box', style: { width: 100, height: 40 },
                    meta: { overrides, defaultValue: family.metadata.parameters[1].defaultValue } });
                }
                """), entry);
    }

    @Test void sharedIntAndVec3FixtureCrossesActualJavetTransport() throws Exception {
        var module = module();
        var props = UiProps.fromDetachedSnapshot(Map.of(
                "material", metadata(), "mode", -2, "axis", List.of(0, 0.5, 1)));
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

            // Same agreed values at the native endpoint; the A1 script decoder bridge is merged separately.
            var definition = new UiMaterialContract.Definition<>(
                    new UiMaterialContract.Key<>(Identifier.parse("test:material/typed"), Typed.class),
                    new Typed(-2, new UiMaterialContract.Vector3(0f, .5f, 1f)),
                    List.of(
                            UiMaterialContract.Parameter.writableInt("mode", UiMaterialContract.Unit.VALUE, -2, 3, Typed::mode),
                            UiMaterialContract.Parameter.writableVector3("axis", UiMaterialContract.Unit.SCALAR, 0f, 1f,
                                    Typed::axis)),
                    value -> UiMaterialContract.Inputs.NONE,
                    (base, values) -> new Typed(values.integer("mode"), values.vector3("axis")));
            var nativeInstance = definition.instantiate(Map.of(
                    "mode", ((Number) overrides.get("mode")).intValue(),
                    "axis", new UiMaterialContract.Vector3(
                            ((Number) axis.get(0)).floatValue(), ((Number) axis.get(1)).floatValue(),
                            ((Number) axis.get(2)).floatValue())));
            assertEquals(-2, nativeInstance.value().mode());
            assertEquals(new UiMaterialContract.Vector3(0f, .5f, 1f), nativeInstance.value().axis());
        }
    }

    @Test void sharedRejectionsFailInJavascriptBeforeReturningOverrides() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (var patch : List.of(
                    Map.<String, Object>of("mode", 1.5, "axis", List.of(0, 0.5, 1)),
                    Map.<String, Object>of("mode", 4, "axis", List.of(0, 0.5, 1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 0.5, 1.1)),
                    Map.<String, Object>of("mode", -2, "axis", List.of(0, 0.5)))) {
                var props = UiProps.fromDetachedSnapshot(Map.of(
                        "material", metadata(), "mode", patch.get("mode"), "axis", patch.get("axis")));
                var result = instance.renderTracked(module,
                        new UiScriptRenderContext(1, 0, 0, 100, 40, props));
                assertFalse(result.success(), () -> "expected rejection for " + patch);
            }
        }
    }
}
