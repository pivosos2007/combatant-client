/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.primitive.UiMaterialComponent;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiMaterialOperations;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static combatant.client.render.engine.ui.material.UiMaterialContract.Unit.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptMaterialAuthoringTest {
    private static final Identifier CUSTOM = Identifier.fromNamespaceAndPath("test", "material/custom");

    @Test void actualJavetValuesResolveToNativeMaterialOperation() throws Exception {
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var entry = UiScriptModuleId.of("combatant:test/material-authoring.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                export function render(ctx) {
                  return ui.box({key:'box',style:{width:100,height:40},meta:{overrides:{
                    intensity:ctx.props.intensity,tint:'#80123456',enabled:false
                  }}});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("intensity", .25d))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(result.root().isDetachedSnapshot());
            var material = UiScriptMaterials.instantiate(admission,
                    result.root().metadata().get("overrides"));
            assertEquals(.25f, Float.intBitsToFloat(material.value().word(0)));
            assertEquals(0x80123456, material.value().word(1));
            assertEquals(0, material.value().word(2));
            assertEquals(.65f, Float.intBitsToFloat(definition.defaults().word(0)));
            var operation = assertInstanceOf(UiMaterialOperations.MaterialPrimitive.class,
                    UiMaterialComponent.material(UiShape.rect(0, 0, 100, 40), UiPaint.solid(-1), material));
            assertSame(material.value(), operation.material());
        }
    }

    private record Custom(float level, int tint, boolean input, String fixed) { }

    private static UiMaterialContract.Definition<Custom> definition(AtomicInteger calls) {
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(CUSTOM, Custom.class),
                new Custom(.5f, -1, false, "fixed"), List.of(
                UiMaterialContract.Parameter.writableFloating("level", FRACTION, 0f, 1f, Custom::level),
                UiMaterialContract.Parameter.writableValue("tint", Integer.class, ARGB, Custom::tint),
                UiMaterialContract.Parameter.writableValue("input", Boolean.class, VALUE, Custom::input),
                UiMaterialContract.Parameter.value("fixed", String.class, VALUE, Custom::fixed)),
                value -> value.input() ? UiMaterialContract.Inputs.BACKDROP : UiMaterialContract.Inputs.NONE,
                (base, values) -> {
                    calls.incrementAndGet();
                    return new Custom(values.floating("level"), values.get("tint", Integer.class),
                            values.get("input", Boolean.class), base.fixed());
                });
    }

    @Test void schemaDrivenDecodingWorksForNewDefinitionsWithoutPerMaterialGlue() {
        var calls = new AtomicInteger();
        var definition = definition(calls);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        for (Object tint : List.of("#80123456", 0x80123456, (double) (0x80123456L & 0xffffffffL))) {
            var material = UiScriptMaterials.instantiate(admission,
                    Map.of("level", .25d, "tint", tint));
            assertEquals(.25f, material.value().level());
            assertEquals(0x80123456, material.value().tint());
            assertEquals("fixed", material.value().fixed());
        }
        var unsigned = UiScriptMaterials.instantiate(admission,
                    Map.of("tint", 0x80123456L & 0xffffffffL));
        assertEquals(0x80123456, unsigned.value().tint());
        var six = UiScriptMaterials.instantiate(admission,
                    Map.of("tint", "#abcdef"));
        assertEquals(0xffabcdef, six.value().tint());
        var empty = UiScriptMaterials.instantiate(admission,
                    Map.of());
        assertSame(definition.defaults(), empty.value());
        assertEquals(5, calls.get());
        assertEquals(.5f, definition.defaults().level());
    }

    @Test void malformedValuesNeverReachFactoryAndInputPolicyIsSeparate() {
        var calls = new AtomicInteger();
        var definition = definition(calls);
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        for (Object invalid : List.of(Map.of("level", "0.5"), Map.of("level", Double.NaN),
                Map.of("level", Double.POSITIVE_INFINITY), Map.of("level", Double.MAX_VALUE),
                Map.of("level", Double.MIN_VALUE), Map.of("level", 1.1d), Map.of("level", BigInteger.ONE),
                Map.of("level", Long.MAX_VALUE), Map.of("tint", "#123"), Map.of("tint", "#１２３４５６"),
                Map.of("tint", 1.5d), Map.of("tint", 0x100000000L), Map.of("input", 1),
                Map.of("fixed", "fixed"), Map.of("unknown", 1), Map.of(1, true), List.of())) {
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission,
                    invalid));
        }
        var nullValue = new HashMap<String, Object>();
        nullValue.put("tint", null);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission,
                    nullValue));
        assertEquals(0, calls.get());
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission,
                    Map.of("input", true)));
        assertEquals(1, calls.get());
        assertFalse(definition.defaults().input());
        var allowedAdmission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.BACKDROP::equals);
        var allowed = UiScriptMaterials.instantiate(allowedAdmission, Map.of("input", true));
        assertEquals(UiMaterialContract.Inputs.BACKDROP, allowed.requiredInputs());
    }

    @Test void resourceInputsStayNativeAndMustBeAdmittedEvenWithoutOverrides() {
        var texture = UiMaterialTextureInput.deferred(Map.of("assetType", "material-pattern", "asset", "original-pattern"));
        var definition = UiShaderMaterialSpec.definition(
                Identifier.parse("test:material/shader/pattern"),
                Identifier.parse("combatant:shaders/ui/materials/custom/texture_tint.glsl"),
                List.of(new UiShaderMaterialSpec.Scalar("intensity", FRACTION, 0f, 1f, .5f)),
                List.of(new UiShaderMaterialSpec.Texture("pattern", texture)));
        var inputs = new UiMaterialContract.Inputs(UiMaterialLightingSpec.Source.NONE, false, true);
        var denied = new UiMaterialContract.Admission<>(definition, () -> definition, UiMaterialContract.Inputs.NONE::equals);
        var admitted = new UiMaterialContract.Admission<>(definition, () -> definition, inputs::equals);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(denied,
                    Map.of()));
        for (Object override : List.of("other-pattern", Map.of("asset", "other-pattern"), texture)) {
            assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admitted,
                    Map.of("pattern", override)));
        }
        var instance = UiScriptMaterials.instantiate(admitted,
                    Map.of("intensity", .2d));
        assertEquals(.2f, Float.intBitsToFloat(instance.value().word(0)));
        assertEquals(inputs, instance.requiredInputs());
        assertSame(texture, instance.value().textures().getFirst());
        assertFalse(instance.value().texturesBound());
    }

    @Test void ownerReplacementAndRevocationRejectExactDefinition() {
        var calls = new AtomicInteger();
        var definition = definition(calls);
        var foreign = definition(new AtomicInteger());
        var ownerSlot = new AtomicReference<>(definition);
        var foreignAdmission = new UiMaterialContract.Admission<>(definition, () -> foreign, inputs -> true);
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptMaterials.instantiate(foreignAdmission, Map.of("level", .2d)));
        var admission = new UiMaterialContract.Admission<>(definition, ownerSlot::get, inputs -> {
            ownerSlot.set(foreign);
            return true;
        });
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(admission, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptMaterials.instantiate(admission, Map.of("level", .2d)));
        var replacement = new UiMaterialContract.Admission<>(foreign, ownerSlot::get, inputs -> true);
        assertSame(foreign, UiScriptMaterials.instantiate(replacement, Map.of()).definition());
        ownerSlot.set(null);
        assertThrows(IllegalArgumentException.class, () -> UiScriptMaterials.instantiate(replacement, Map.of()));
        assertEquals(0, calls.get());
    }
}
