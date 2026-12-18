/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.primitive.impl.UiBlurOperations;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptEngineProvider;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptBackdropBlur;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptComponent;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptModuleId;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptTestModules;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptRenderContext;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

final class UiScriptBackdropBlurTest {
    private static UiScriptRenderContext context(long frame, String mode, double radius) {
        return new UiScriptRenderContext(frame, 0, 0, 200, 80,
                new UiProps(Map.of("mode", mode, "radius", radius)));
    }

    @Test void ownerProjectionReachesNativeBoxOperationAndKeepsLastGoodOnFailure() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/backdrop-blur.js");
        var api = UiScriptModuleId.of("combatant:api/backdrop-blur.js");
        String library;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/backdrop-blur.js"))) {
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptTestModules.load(Map.of(api, library, entry, """
                import { backdropBlur } from '../api/backdrop-blur.js';
                export function render(ctx) {
                  const root = ui.panel({key:'box',style:{width:200,height:80},meta:{marker:'keep'},
                    children:[ui.text('label')]});
                  switch (ctx.props.mode) {
                    case 'absent': return root;
                    case 'raw': return {...root,meta:{backdropBlur:{radius:ctx.props.radius,brightness:1,opacity:1,mask:null}}};
                    case 'native': return {...root,props:{backdropBlur:{radius:8}}};
                    case 'glass': return {...root,style:{...root.style,liquidGlass:true},
                      meta:{backdropBlur:{radius:8,brightness:1,opacity:1,mask:null}}};
                    default: return ui.modify(root,backdropBlur.modifier(ctx.props.radius,
                      {brightness:.75,opacity:.5,mask:{from:0,to:1,angle:0}}));
                  }
                }
                """), entry);
        try (var engine = UiScriptEngineProvider.javet(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var component = UiScriptBackdropBlur.bind(script);
            var root = component.render(context(1, "normal", 12));
            assertFalse(root.isDetachedSnapshot());
            assertEquals("box", root.key());
            assertEquals("keep", root.metadata().get("marker"));
            assertTrue(root.children().getFirst().isDetachedSnapshot());
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, root);
            var spec = assertInstanceOf(UiBlurSpec.class, mounted.props().get("backdropBlur"));
            var mask = mounted.props().get("blurMask");
            assertEquals(new UiBlurSpec(12, .75f, .5f), spec);
            var draw = assertInstanceOf(UiBlurOperations.LogicalBackdropBlurRect.class,
                    UiBoxRenderer.nativeBackdropBlurOperation(spec, mask, new UiBounds(10, 20, 200, 80), 8, 2, .5f));
            assertEquals(UiBackdropRequest.SceneSource.CURRENT_TARGET, draw.source());
            assertEquals(24f, draw.renderRadius());
            assertEquals(.75f, draw.brightness());
            assertEquals(.25f, draw.alpha());
            assertEquals(0, draw.mask().topLeft() >>> 24);
            assertEquals(255, draw.mask().topRight() >>> 24);
            for (String mode : new String[]{"raw", "native", "glass"}) {
                assertThrows(IllegalArgumentException.class,
                        () -> reconciler.reconcile(mounted, component.render(context(2, mode, -1))));
                assertSame(spec, mounted.props().get("backdropBlur"));
                assertSame(mask, mounted.props().get("blurMask"));
            }
            var disabled = component.render(context(3, "normal", 0));
            assertNull(UiBoxRenderer.nativeBackdropBlurOperation(disabled.props().get("backdropBlur"),
                    disabled.props().get("blurMask"), new UiBounds(10, 20, 200, 80), 8, 2, 1));
            var absent = component.render(context(4, "absent", 0));
            assertTrue(absent.isDetachedSnapshot());
            assertSame(mounted, reconciler.reconcile(mounted, absent));
            assertFalse(mounted.props().containsKey("backdropBlur"));
            assertFalse(mounted.props().containsKey("blurMask"));
        }
    }
}
