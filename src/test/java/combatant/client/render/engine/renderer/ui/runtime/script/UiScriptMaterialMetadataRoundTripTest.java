/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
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
                    UiMaterialContract.Parameter.<Boolean, Boolean>writableValue("p", Boolean.class, unit, value -> value));
            for (var candidate : candidates) {
                String kind = UiScriptMaterials.kind(candidate);
                if (kind != null) expected.computeIfAbsent(kind, key -> new HashSet<>()).add(unit.name());
            }
        }
        var contract = JsonParser.parseString(UiAuthoringContract.rawJson()).getAsJsonObject();
        var kinds = contract.getAsJsonObject("materialParameterKinds");
        assertEquals(expected.keySet(), kinds.keySet());
        for (var entry : expected.entrySet()) {
            Set<String> units = new HashSet<>();
            for (var unit : kinds.getAsJsonObject(entry.getKey()).getAsJsonArray("units")) {
                assertTrue(units.add(unit.getAsString()));
            }
            assertEquals(entry.getValue(), units);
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
                  const overrides = family.overrides({intensity: ctx.props.intensity, tint:'#80123456', enabled:false});
                  return ui.box({key:'box',style:{width:100,height:40},meta:{overrides}});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("material", UiScriptMaterialMetadata.describe(admission), "intensity", .2d))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var overrides = result.root().metadata().get("overrides");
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
            var replacement = new UiMaterialContract.Admission<>(next, current::get,
                    UiMaterialContract.Inputs.NONE::equals);
            var rendered = instance.renderTracked(module, new UiScriptRenderContext(2, 1, 1, 100, 40,
                    new UiProps(Map.of("material", UiScriptMaterialMetadata.describe(replacement), "intensity", .4d))));
            assertTrue(rendered.success(), () -> String.valueOf(rendered.error()));
            var admitted = UiScriptMaterials.instantiate(replacement, rendered.root().metadata().get("overrides"));
            assertSame(next, admitted.definition());
            assertEquals(.4f, Float.intBitsToFloat(admitted.value().word(0)));
            current.set(null);
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(replacement, overrides));
        }
    }
}
