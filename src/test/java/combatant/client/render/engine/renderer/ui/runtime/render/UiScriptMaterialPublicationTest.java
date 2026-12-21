/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEngineProvider;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptComponent;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptMaterialMetadata;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptMaterials;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleId;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptTestModules;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptRenderContext;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptMaterialPublicationTest {
    private static UiScriptRenderContext context(long frame, double intensity, boolean raw) {
        return new UiScriptRenderContext(frame, 0, 0, 100, 40,
                new UiProps(Map.of("intensity", intensity, "raw", raw)));
    }

    @Test
    void scriptCandidateEntersNativeBackgroundRouteAndRejectedUpdateKeepsMountedValue() throws Exception {
        var definition = UiTintBandMaterial.DEFINITION;
        var current = new AtomicReference<>(definition);
        var admission = new UiMaterialContract.Admission<>(definition, current::get,
                UiMaterialContract.Inputs.NONE::equals);
        var registry = new UiAssetRegistry();
        var entry = UiScriptModuleId.of("combatant:test/material-publication.js");
        String library;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/materials.js"))) {
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/materials.js"), library, entry, """
                import { materials } from '../api/materials.js';
                export function render(ctx) {
                  if (ctx.props.omit) return ui.panel({key:'surface',children:[ui.text('label')]});
                  const family = materials.define(ctx.props.material);
                  const overrides = ctx.props.raw ? { intensity: ctx.props.intensity } :
                    family.overrides({intensity: ctx.props.intensity, tint:'#80123456', enabled:false});
                  return ui.panel({key:'surface',style:{width:100,height:40,backgroundColor:'#ffffff'},
                    meta:{overrides},children:[ui.text('label')]});
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var component = UiScriptMaterials.bindBackground(script, registry, admission);
            var first = component.render(context(1, .2d, false));
            assertFalse(first.isDetachedSnapshot());
            assertEquals("surface", first.key());
            assertTrue(first.children().getFirst().isDetachedSnapshot());
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, first);
            var firstBinding = assertInstanceOf(UiRetainedMaterial.class, mounted.props().get("backgroundMaterial"));
            var firstValue = assertInstanceOf(UiShaderMaterialSpec.class, firstBinding.resolve(registry, null));
            assertEquals(.2f, Float.intBitsToFloat(firstValue.word(0)));
            assertEquals(0x80123456, firstValue.word(1));
            assertEquals(0, firstValue.word(2));
            assertNull(firstBinding.resolve(new UiAssetRegistry(), null));

            // Bypass JS validation deliberately: publication must still reject the raw override.
            assertThrows(IllegalArgumentException.class,
                    () -> reconciler.reconcile(mounted, component.render(context(2, 2d, true))));
            assertSame(firstBinding, mounted.props().get("backgroundMaterial"));
            assertSame(firstValue, firstBinding.resolve(registry, null));

            var next = reconciler.reconcile(mounted, component.render(context(3, .4d, false)));
            assertSame(mounted, next);
            var nextBinding = assertInstanceOf(UiRetainedMaterial.class, next.props().get("backgroundMaterial"));
            var nextValue = assertInstanceOf(UiShaderMaterialSpec.class, nextBinding.resolve(registry, null));
            assertEquals(.4f, Float.intBitsToFloat(nextValue.word(0)));
            assertEquals(.2f, Float.intBitsToFloat(firstValue.word(0)));
            assertThrows(IllegalArgumentException.class, () -> component.render(new UiScriptRenderContext(
                    4, 0, 0, 100, 40, UiProps.of("material", "foreign"))));

            var omitted = component.render(new UiScriptRenderContext(4, 0, 0, 100, 40, UiProps.of("omit", true)));
            assertTrue(omitted.isDetachedSnapshot());
            assertSame(mounted, reconciler.reconcile(mounted, omitted));
            assertFalse(mounted.props().containsKey("backgroundMaterial"));
            assertSame(mounted, reconciler.reconcile(mounted, component.render(context(4, .4d, false))));
            assertInstanceOf(UiRetainedMaterial.class, mounted.props().get("backgroundMaterial"));

            // Same identifier/schema is not the same owner generation.
            var replacement = new UiMaterialContract.Definition<>(definition.key(), definition.defaults(),
                    definition.parameters(), definition.inputs(), definition.factory());
            current.set(replacement);
            assertThrows(IllegalArgumentException.class, () -> component.render(context(5, .6d, false)));
            assertNull(nextBinding.resolve(registry, null));
            var fresh = new UiMaterialContract.Admission<>(replacement, current::get, UiMaterialContract.Inputs.NONE::equals);
            var freshRoot = UiScriptMaterials.bindBackground(script, registry, fresh).render(context(6, .6d, false));
            var freshBinding = assertInstanceOf(UiRetainedMaterial.class, freshRoot.props().get("backgroundMaterial"));
            assertEquals(.6f, Float.intBitsToFloat(assertInstanceOf(UiShaderMaterialSpec.class,
                    freshBinding.resolve(registry, null)).word(0)));
        }
    }

    @Test
    void typedIntAndVectorPublicationKeepsLastAcceptedMaterialAfterInvalidOverride() throws Exception {
        var definition = UiShaderMaterialSpec.definition(
                net.minecraft.resources.Identifier.parse("test:material/typed-publication"),
                net.minecraft.resources.Identifier.parse("combatant:shaders/ui/materials/custom/typed_publication.glsl"),
                java.util.List.of(
                        new UiShaderMaterialSpec.Int("mode", UiMaterialContract.Unit.VALUE, -2, 3, -2),
                        new UiShaderMaterialSpec.Vector3("axis", UiMaterialContract.Unit.SCALAR, 0f, 1f,
                                new UiMaterialContract.Vector3(0f, .5f, 1f))));
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var registry = new UiAssetRegistry();
        var entry = UiScriptModuleId.of("combatant:test/typed-material-publication.js");
        var module = UiScriptTestModules.load(Map.of(entry, """
                export function render(ctx) {
                  const overrides = ctx.props.invalid
                    ? { mode:1.5, axis:[0,0.5,1] }
                    : { mode:ctx.props.mode, axis:ctx.props.axis };
                  return ui.panel({key:'surface',style:{width:100,height:40},meta:{overrides}});
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var component = UiScriptMaterials.bindBackground(script, registry, admission);
            var first = component.render(new UiScriptRenderContext(1, 0, 0, 100, 40,
                    new UiProps(Map.of("mode", -2, "axis", java.util.List.of(0, .5, 1), "invalid", false))));
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, first);
            var binding = assertInstanceOf(UiRetainedMaterial.class, mounted.props().get("backgroundMaterial"));
            var resolved = assertInstanceOf(UiShaderMaterialSpec.class, binding.resolve(registry, null));
            assertEquals(-2, resolved.word(0));
            assertEquals(Float.floatToRawIntBits(0f), resolved.word(1));
            assertEquals(Float.floatToRawIntBits(.5f), resolved.word(2));
            assertEquals(Float.floatToRawIntBits(1f), resolved.word(3));
            assertSame(binding, mounted.props().get("backgroundMaterial"));

            assertThrows(IllegalArgumentException.class, () -> reconciler.reconcile(mounted, component.render(
                    new UiScriptRenderContext(2, 0, 0, 100, 40,
                            new UiProps(Map.of("invalid", true, "mode", -2, "axis", java.util.List.of(0, .5, 1)))))));
            assertSame(binding, mounted.props().get("backgroundMaterial"));
            assertSame(resolved, binding.resolve(registry, null));
            assertTrue(binding.admitsPublication(registry));
        }
    }

    @Test
    void projectionPreservesDetachedShellFieldsAndRejectsNativeSlotInjection() {
        var definition = UiTintBandMaterial.DEFINITION;
        var admission = new UiMaterialContract.Admission<>(definition, () -> definition,
                UiMaterialContract.Inputs.NONE::equals);
        var registry = new UiAssetRegistry();
        var template = UiNodeSpec.panel("surface", null);
        var root = UiNodeSpec.fromDetachedSnapshot(template.key(), template.type(), UiProps.EMPTY,
                template.style(), template.styleClass(), template.inlineStyle(), Map.of("click", "test:click"),
                Map.of("label", "retained"), template.children());
        var projected = UiScriptMaterials.projectBackground(registry, admission, root, Map.of());
        assertFalse(projected.isDetachedSnapshot());
        assertTrue(root.isDetachedSnapshot());
        assertFalse(root.props().containsKey("backgroundMaterial"));
        assertEquals(root.key(), projected.key());
        assertEquals(root.type(), projected.type());
        assertSame(root.style(), projected.style());
        assertSame(root.inlineStyle(), projected.inlineStyle());
        assertEquals(root.events(), projected.events());
        assertEquals(root.metadata(), projected.metadata());
        assertEquals(root.children(), projected.children());
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptMaterials.projectBackground(registry, admission, template, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptMaterials.projectBackground(registry, admission, root, null));
        for (String slot : new String[]{"backgroundMaterial", "backgroundPaint"}) {
            var forged = UiNodeSpec.fromDetachedSnapshot(root.key(), root.type(),
                    UiProps.fromDetachedSnapshot(Map.of(slot, Map.of("id", "foreign"))), root.style(),
                    root.styleClass(), root.inlineStyle(), root.events(), root.metadata(), root.children());
            assertThrows(IllegalArgumentException.class,
                    () -> UiScriptMaterials.projectBackground(registry, admission, forged, Map.of()));
        }
        var denied = new UiMaterialContract.Admission<>(definition, () -> definition, inputs -> false);
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptMaterials.projectBackground(registry, denied, root, Map.of()));
        assertEquals(definition.key().id().toString(), UiScriptMaterialMetadata.describe(admission).get("id"));
    }
}
