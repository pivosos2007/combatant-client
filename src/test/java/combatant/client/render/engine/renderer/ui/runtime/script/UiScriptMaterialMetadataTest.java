/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import com.google.gson.JsonParser;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.ui.material.UiMaterialContract.Unit.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiScriptMaterialMetadataTest {
    private static final Identifier ID = Identifier.parse("test:material/metadata");
    private static final Identifier TINT = Identifier.parse("combatant:material/shader/tint-band");

    private record Values(float strength, int tint, boolean enabled, String internal, String texture) { }

    private static UiMaterialContract.Definition<Values> definition(float strength) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(ID, Values.class),
                new Values(strength, 0x80123456, true, "private", "native-request"), List.of(
                        UiMaterialContract.Parameter.writableFloating("strength", FRACTION, 0f, 1f, Values::strength),
                        UiMaterialContract.Parameter.writableValue("tint", Integer.class, ARGB, Values::tint),
                        UiMaterialContract.Parameter.writableValue("enabled", Boolean.class, VALUE, Values::enabled),
                        UiMaterialContract.Parameter.value("internal", String.class, VALUE, Values::internal),
                        UiMaterialContract.Parameter.writableValue("texture", String.class, VALUE, Values::texture)),
                v -> UiMaterialContract.Inputs.NONE, (base, v) -> new Values(v.floating("strength"),
                        v.get("tint", Integer.class), v.get("enabled", Boolean.class), base.internal(),
                        v.get("texture", String.class)));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parameters(Map<String, Object> metadata) {
        return (List<Map<String, Object>>) metadata.get("parameters");
    }

    @Test void metadataIsDerivedFromDefinitionAndMatchesNativeDecoder() {
        var definition = definition(.2f);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        assertEquals(ID.toString(), metadata.get("id"));
        var parameters = parameters(metadata);
        assertEquals(List.of("strength", "tint", "enabled"), parameters.stream().map(p -> p.get("name")).toList());
        assertEquals(List.of("float", "argb", "bool"), parameters.stream().map(p -> p.get("kind")).toList());
        assertEquals(List.of(0f, 1f), parameters.getFirst().get("range"));
        assertEquals(.2f, parameters.getFirst().get("defaultValue"));
        assertNull(parameters.get(1).get("range"));
        assertTrue(parameters.get(1).containsKey("range"));
        assertEquals(0x80123456, parameters.get(1).get("defaultValue"));
        assertEquals(Map.of("lighting", "NONE", "explicitBackdrop", false, "materialTexture", false),
                metadata.get("defaultInputs"));
        assertThrows(UnsupportedOperationException.class, () -> metadata.put("id", "foreign"));
        assertThrows(UnsupportedOperationException.class, () -> parameters.clear());
        assertThrows(UnsupportedOperationException.class, () -> parameters.getFirst().put("name", "foreign"));
        var schema = JsonParser.parseString(UiAuthoringContract.rawJson()).getAsJsonObject()
                .getAsJsonObject("materialParameterKinds");
        assertEquals(3, schema.size());
        for (var parameter : parameters) {
            var kind = schema.getAsJsonObject((String) parameter.get("kind"));
            assertNotNull(kind);
            assertEquals(parameter.get("defaultValue") instanceof Boolean ? "boolean" : "number",
                    kind.get("valueType").getAsString());
            assertEquals(parameter.get("range") != null, kind.get("range").getAsBoolean());
            var instance = UiScriptMaterials.instantiate(admission,
                    Map.of(parameter.get("name"), parameter.get("defaultValue")));
            assertEquals(definition.defaults(), instance.value());
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission,
                    Map.of("texture", "unadmitted")));
    }

    @Test void replacementAndForeignDefinitionDoNotAuthorizeOldMetadata() {
        var old = definition(.2f);
        var ownerSlot = new AtomicReference<>(old);
        var oldAdmission = new UiMaterialContract.Admission<>(old, ownerSlot::get, inputs -> true);
        var snapshot = UiScriptMaterialMetadata.describe(oldAdmission);
        var replacement = definition(.8f);
        ownerSlot.set(replacement);
        var nextAdmission = new UiMaterialContract.Admission<>(replacement, ownerSlot::get, inputs -> true);
        assertEquals(.2f, parameters(snapshot).getFirst().get("defaultValue"));
        assertEquals(.8f, parameters(UiScriptMaterialMetadata.describe(nextAdmission)).getFirst().get("defaultValue"));
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(oldAdmission));
        var foreignAdmission = new UiMaterialContract.Admission<>(replacement, () -> old, inputs -> true);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(foreignAdmission));
        ownerSlot.set(null);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(nextAdmission));
    }

    @Test void revocationDuringMetadataReadIsRejected() {
        var mutate = new AtomicBoolean();
        var ownerSlot = new AtomicReference<UiMaterialContract.Definition<Float>>();
        var key = new UiMaterialContract.Key<>(ID, Float.class);
        var original = new UiMaterialContract.Definition<>(key, .3f, List.of(
                UiMaterialContract.Parameter.writableFloating("strength", FRACTION, 0f, 1f, value -> {
                    if (mutate.get()) ownerSlot.set(null);
                    return value;
                })), value -> UiMaterialContract.Inputs.NONE, (base, v) -> v.floating("strength"));
        ownerSlot.set(original);
        var admission = new UiMaterialContract.Admission<>(original, ownerSlot::get, inputs -> true);
        mutate.set(true);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(admission));
    }

    @Test void metadataDoesNotAdmitInputsOrSurviveOwnerGeneration() {
        var definition = definition(.2f);
        var live = new AtomicBoolean(true);
        var policyCalls = new AtomicInteger();
        var admission = new UiMaterialContract.Admission<>(definition, () -> live.get() ? definition : null,
                inputs -> { policyCalls.incrementAndGet(); return false; });
        assertEquals(ID.toString(), UiScriptMaterialMetadata.describe(admission).get("id"));
        assertEquals(0, policyCalls.get());
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, Map.of()));
        assertEquals(1, policyCalls.get());
        live.set(false);
        // A new generation can use the same static definition without reviving the old authority.
        var replacement = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> true);
        assertSame(definition, UiScriptMaterials.instantiate(replacement, Map.of()).definition());
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterialMetadata.describe(admission));
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, Map.of()));
        assertEquals(1, policyCalls.get());
    }

    @Test void nativeMetadataRoundTripsThroughActualScriptTransport() throws Exception {
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var entry = UiScriptModuleId.of("combatant:test/material-metadata.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                export function render(ctx) {
                  const schema = ctx.props.material;
                  const overrides = Object.fromEntries(schema.parameters.map(p => [p.name, p.defaultValue]));
                  overrides.intensity = .25;
                  return ui.box({key:'box',style:{width:100,height:40},meta:{id:schema.id,overrides}});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("material", metadata))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertEquals(TINT.toString(), result.root().metadata().get("id"));
            var material = UiScriptMaterials.instantiate(admission,
                    result.root().metadata().get("overrides"));
            assertEquals(.25f, Float.intBitsToFloat(material.value().word(0)));
            assertEquals(definition.defaults().word(1), material.value().word(1));
            assertEquals(definition.defaults().word(2), material.value().word(2));
        }
    }

    @Test void sparseAuthoringUsesActualDefinitionAndNativeDecoder() throws Exception {
        var definition = definition(.2f);
        var owner = new AtomicReference<>(definition);
        var admission = new UiMaterialContract.Admission<>(definition, owner::get, UiMaterialContract.Inputs.NONE::equals);
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var api = UiScriptModuleId.of("combatant:api/materials.js");
        var entry = UiScriptModuleId.of("combatant:test/material-overrides.js");
        String source;
        try (var stream = Objects.requireNonNull(UiScriptMaterialMetadataTest.class
                .getResourceAsStream("/assets/combatant/ui/api/materials.js"))) {
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, source, entry, """
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  const family = materials.define(ctx.props.material);
                  const overrides = family.overrides({strength:.25,tint:'#70123456',enabled:false});
                  let rejected = false;
                  try { family.overrides({texture:'unadmitted'}); } catch (e) { rejected = true; }
                  if (!rejected || !Object.isFrozen(overrides)) throw Error('invalid material authoring');
                  return ui.box({key:'box',style:{width:100,height:40},meta:{overrides}});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("material", metadata))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var overrides = result.root().metadata().get("overrides");
            var material = UiScriptMaterials.instantiate(admission, overrides);
            admission.requireInstance(material);
            assertEquals(new Values(.25f, 0x70123456, false, "private", "native-request"), material.value());
            owner.set(definition(.8f));
            assertThrows(IllegalArgumentException.class, () -> admission.requireInstance(material));
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, overrides));
        }
    }
}
