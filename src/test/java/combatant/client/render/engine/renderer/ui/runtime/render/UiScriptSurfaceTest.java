/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEngineProvider;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptComponent;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleId;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptTestModules;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSurface;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptSurfaceTest {
    private static String library(String name) throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptSurfaceTest.class.getResourceAsStream(
                "/assets/combatant/ui/api/" + name))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiScriptRenderContext context(long frame, String mode) {
        return new UiScriptRenderContext(frame, 0, 0, 200, 80, UiProps.of("mode", mode));
    }

    @Test void materialAndBlurPublishTogetherOrNotAtAll() throws Exception {
        var definition = UiTintBandMaterial.DEFINITION;
        var current = new AtomicReference<>(definition);
        var allowed = new AtomicBoolean(true);
        var admission = new UiMaterialContract.Admission<>(definition, current::get,
                inputs -> allowed.get() && UiMaterialContract.Inputs.NONE.equals(inputs));
        var registry = new UiAssetRegistry();
        var entry = UiScriptModuleId.of("combatant:test/surface.js");
        var module = UiScriptTestModules.load(Map.of(
                UiScriptModuleId.of("combatant:api/materials.js"), library("materials.js"),
                UiScriptModuleId.of("combatant:api/backdrop-blur.js"), library("backdrop-blur.js"), entry, """
                import { materials } from '../api/materials.js';
                import { backdropBlur } from '../api/backdrop-blur.js';
                export function render(ctx) {
                  const root = ui.panel({key:'surface',style:{width:200,height:80,backgroundColor:'#ffffff'},
                    meta:{marker:'keep'},children:[ui.text('label')]});
                  const material = materials.define(ctx.props.material).background({intensity:.25});
                  const blur = backdropBlur.modifier(12,{brightness:.75,opacity:.5,mask:{from:0,to:1,angle:0}});
                  const mode = ctx.props.mode;
                  switch (mode) {
                    case 'none': return root;
                    case 'material': return ui.modify(root,material);
                    case 'blur': return ui.modify(root,blur);
                    case 'reverse': return ui.modify(root,blur,material);
                    case 'invalid-material': {
                      const candidate = ui.modify(root,blur);
                      return {...candidate,meta:{...candidate.meta,overrides:{intensity:2}}};
                    }
                    case 'invalid-blur': {
                      const candidate = ui.modify(root,material);
                      return {...candidate,meta:{...candidate.meta,backdropBlur:{radius:-1,brightness:1,opacity:1,mask:null}}};
                    }
                    case 'raw-material': return {...root,props:{backgroundMaterial:{}}};
                    case 'raw-blur': return {...root,props:{blurMask:{}}};
                    case 'glass': return {...ui.modify(root,material,blur),style:{...root.style,liquidGlass:true}};
                    default: return ui.modify(root,material,blur);
                  }
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var component = UiScriptSurface.bind(UiScriptComponent.bind(instance, module), registry, admission);
            var first = component.render(context(1, "both"));
            assertFalse(first.isDetachedSnapshot());
            assertEquals("keep", first.metadata().get("marker"));
            assertTrue(first.children().getFirst().isDetachedSnapshot());
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, first);
            var retained = assertInstanceOf(UiRetainedMaterial.class, mounted.props().get("backgroundMaterial"));
            var value = assertInstanceOf(UiShaderMaterialSpec.class, retained.resolve(registry, null));
            assertEquals(.25f, Float.intBitsToFloat(value.word(0)));
            var spec = assertInstanceOf(UiBlurSpec.class, mounted.props().get("backdropBlur"));
            var mask = mounted.props().get("blurMask");
            var draw = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                    UiBoxRenderer.nativeBackdropBlurOperation(spec, mask, new UiBounds(10, 20, 200, 80), 8, 2, .5f));
            assertEquals(24f, draw.renderRadius());
            assertEquals(.75f, draw.brightness());
            assertEquals(.25f, draw.alpha());
            assertEquals(0, draw.mask().topLeft() >>> 24);
            assertEquals(255, draw.mask().topRight() >>> 24);

            for (String mode : new String[]{"invalid-material", "invalid-blur", "raw-material", "raw-blur", "glass"}) {
                assertThrows(IllegalArgumentException.class,
                        () -> reconciler.reconcile(mounted, component.render(context(2, mode))));
                assertSame(retained, mounted.props().get("backgroundMaterial"));
                assertSame(spec, mounted.props().get("backdropBlur"));
                assertSame(mask, mounted.props().get("blurMask"));
            }
            allowed.set(false);
            assertThrows(IllegalArgumentException.class, () -> component.render(context(3, "both")));
            assertSame(retained, mounted.props().get("backgroundMaterial"));
            assertSame(spec, mounted.props().get("backdropBlur"));
            allowed.set(true);
            var reverse = component.render(context(4, "reverse"));
            assertEquals(spec, reverse.props().get("backdropBlur"));
            assertInstanceOf(UiRetainedMaterial.class, reverse.props().get("backgroundMaterial"));
            assertSame(mounted, reconciler.reconcile(mounted, component.render(context(5, "blur"))));
            assertFalse(mounted.props().containsKey("backgroundMaterial"));
            assertInstanceOf(UiBlurSpec.class, mounted.props().get("backdropBlur"));
            assertSame(mounted, reconciler.reconcile(mounted, component.render(context(6, "material"))));
            assertFalse(mounted.props().containsKey("backdropBlur"));
            assertFalse(mounted.props().containsKey("blurMask"));
            assertInstanceOf(UiRetainedMaterial.class, mounted.props().get("backgroundMaterial"));
            var none = component.render(context(7, "none"));
            assertTrue(none.isDetachedSnapshot());
            assertSame(mounted, reconciler.reconcile(mounted, none));
            assertFalse(mounted.props().containsKey("backgroundMaterial"));
            current.set(null);
            assertThrows(IllegalArgumentException.class, () -> component.render(context(8, "blur")));
            assertThrows(IllegalArgumentException.class, () -> component.render(context(8, "none")));
        }
    }
}
