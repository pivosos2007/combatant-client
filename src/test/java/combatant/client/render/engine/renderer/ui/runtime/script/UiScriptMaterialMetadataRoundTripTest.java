/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptMaterialMetadataRoundTripTest {
    @Test void generatedEnumsMatchNativeWritableParameterKindsAndLightingSources() {
        Map<String, Set<String>> expected = new HashMap<>();
        for (var unit : UiMaterialContract.Unit.values()) {
            List<UiMaterialContract.Parameter<?, ?>> candidates = List.of(
                    UiMaterialContract.Parameter.<Float, Float>writableValue("p", Float.class, unit, value -> value),
                    UiMaterialContract.Parameter.<Integer, Integer>writableValue("p", Integer.class, unit, value -> value),
                    UiMaterialContract.Parameter.<Boolean, Boolean>writableValue("p", Boolean.class, unit, value -> value),
                    UiMaterialContract.Parameter.<Object>writableInt("p", unit, -2, 3, value -> 0),
                    UiMaterialContract.Parameter.<Object>writableVector2("p", unit, 0f, 1f,
                            value -> new UiMaterialContract.Vector2(0f, 0f)),
                    UiMaterialContract.Parameter.<Object>writableVector3("p", unit, 0f, 1f,
                            value -> new UiMaterialContract.Vector3(0f, 0f, 0f)),
                    UiMaterialContract.Parameter.<Object>writableVector4("p", unit, 0f, 1f,
                            value -> new UiMaterialContract.Vector4(0f, 0f, 0f, 0f)));
            for (var candidate : candidates) {
                String kind = UiScriptMaterials.kind(candidate);
                if (kind != null) expected.computeIfAbsent(kind, key -> new HashSet<>()).add(unit.name());
            }
        }
        assertEquals(Set.of("float", "argb", "bool", "int", "vec2", "vec3", "vec4"), expected.keySet());
        assertEquals(Set.of("SCALAR", "FRACTION", "LOGICAL_PX", "DEGREES", "NANOMETRES"), expected.get("float"));
        assertEquals(Set.of("ARGB"), expected.get("argb"));
        assertEquals(Set.of("VALUE"), expected.get("bool"));
        assertEquals(Set.of("SCALAR", "FRACTION", "LOGICAL_PX", "DEGREES", "NANOMETRES", "VALUE"),
                expected.get("int"));
        for (String kind : List.of("vec2", "vec3", "vec4")) {
            assertEquals(Set.of("SCALAR", "FRACTION", "LOGICAL_PX", "DEGREES", "NANOMETRES"), expected.get(kind));
        }
        var contract = JsonParser.parseString(UiAuthoringContract.rawJson()).getAsJsonObject();
        var kinds = contract.getAsJsonObject("materialParameterKinds");
        // A1 and A2 may land separately; a published kind must match natively, and once any new
        // kind is published the paired contract must include the complete shared matrix.
        assertTrue(expected.keySet().containsAll(kinds.keySet()));
        boolean publishesNewKinds = kinds.keySet().stream()
                .anyMatch(kind -> !Set.of("float", "argb", "bool").contains(kind));
        if (publishesNewKinds) assertEquals(expected.keySet(), kinds.keySet());
        for (String kind : kinds.keySet()) {
            Set<String> units = new HashSet<>();
            for (var unit : kinds.getAsJsonObject(kind).getAsJsonArray("units")) {
                assertTrue(units.add(unit.getAsString()));
            }
            assertEquals(expected.get(kind), units);
        }
        Set<String> lighting = new HashSet<>();
        for (var value : contract.getAsJsonArray("materialLightingSources")) {
            assertTrue(lighting.add(value.getAsString()));
        }
        Set<String> nativeLighting = new HashSet<>();
        for (var source : UiMaterialLightingSpec.Source.values()) nativeLighting.add(source.name());
        assertEquals(nativeLighting, lighting);
    }

    @Test void detachedMetadataAndOverridesUseTheCurrentNativeDefinition() throws Exception {
        var first = UiTintBandMaterial.DEFINITION;
        var current = new AtomicReference<>(first);
        var admission = new UiMaterialContract.Admission<>(first, current::get,
                UiMaterialContract.Inputs.NONE::equals);
        var entry = UiScriptModuleId.of("combatant:test/material-metadata-roundtrip.js");
        String library;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/materials.js"))) {
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/materials.js"), library, entry, """
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  const family = materials.define(ctx.props.material);
                  return ui.modify(ui.panel({key:'box',style:{width:100,height:40,backgroundColor:'#ffffff'},
                    meta:{marker:'preserved'}}),
                    family.background({intensity: ctx.props.intensity, tint:'#80123456', enabled:false}));
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("material", UiScriptMaterialMetadata.describe(admission), "intensity", .2d))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertEquals("box", result.root().key());
            assertEquals("preserved", result.root().metadata().get("marker"));
            assertFalse(result.root().props().containsKey("backgroundMaterial"));
            var overrides = result.root().metadata().get("overrides");
            var registry = new UiAssetRegistry();
            var candidate = UiScriptMaterials.projectBackground(registry, admission, result.root(), overrides);
            assertFalse(candidate.isDetachedSnapshot());
            assertInstanceOf(UiRetainedMaterial.class, candidate.props().get("backgroundMaterial"));
            assertEquals(result.root().key(), candidate.key());
            assertEquals(result.root().metadata(), candidate.metadata());
            assertFalse(result.root().props().containsKey("backgroundMaterial"));
            var material = UiScriptMaterials.instantiate(admission, overrides);
            assertSame(first, material.definition());
            assertEquals(.2f, Float.intBitsToFloat(material.value().word(0)));
            assertEquals(0x80123456, material.value().word(1));
            assertEquals(0, material.value().word(2));
            // Same key and schema do not make a new native definition the same owner authority.
            var next = new UiMaterialContract.Definition<UiShaderMaterialSpec>(first.key(), first.defaults(),
                    first.parameters(), first.inputs(), first.factory());
            current.set(next);
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, overrides));
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(admission));
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.projectBackground(
                    registry, admission, result.root(), overrides));
            var replacement = new UiMaterialContract.Admission<>(next, current::get,
                    UiMaterialContract.Inputs.NONE::equals);
            var rendered = instance.renderTracked(module, new UiScriptRenderContext(2, 1, 1, 100, 40,
                    new UiProps(Map.of("material", UiScriptMaterialMetadata.describe(replacement), "intensity", .4d))));
            assertTrue(rendered.success(), () -> String.valueOf(rendered.error()));
            var updated = UiScriptMaterials.projectBackground(registry, replacement, rendered.root(),
                    rendered.root().metadata().get("overrides"));
            assertInstanceOf(UiRetainedMaterial.class, updated.props().get("backgroundMaterial"));
            assertNotSame(candidate.props().get("backgroundMaterial"), updated.props().get("backgroundMaterial"));
            var admitted = UiScriptMaterials.instantiate(replacement, rendered.root().metadata().get("overrides"));
            assertSame(next, admitted.definition());
            assertEquals(.4f, Float.intBitsToFloat(admitted.value().word(0)));
            current.set(null);
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(replacement, overrides));
        }
    }
}
