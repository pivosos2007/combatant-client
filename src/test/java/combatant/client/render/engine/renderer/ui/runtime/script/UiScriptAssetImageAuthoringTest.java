/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Actual Javet ingress for A2-V25-008 unversioned image branches and player-head second layer. */
final class UiScriptAssetImageAuthoringTest {
    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/asset-image-authoring.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        for (String file : new String[]{"ui.js", "range.js", "paint.js", "assets.js", "asset-image.js"}) {
            if (!file.equals("ui.js")) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file), UiScriptTestModules.apiSource(file));
            }
        }
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { assets } from '../api/assets.js';
                import { assetImage } from '../api/asset-image.js';
                import { paint } from '../api/paint.js';
                export function render(ctx) {
                  const request = assets.request('provider', 'combatant:request', 20, 30);
                  let options = { key: 'art' };
                  if (ctx.props.mode === 'tint') options = { key: 'art', tint: '#80123456' };
                  if (ctx.props.mode === 'svg-gradient') options = { key: 'art', alphaMask: true,
                    gradient: paint.linear('#00000000', '#FFFFFFFF', 45) };
                  if (ctx.props.mode === 'head-layer') options = { key: 'art', secondLayer: false };
                  if (ctx.props.mode === 'bad-alpha') options = { key: 'art', alphaMask: true };
                  if (ctx.props.mode === 'bad-layer') options = { key: 'art', secondLayer: true };
                  return assetImage.present(request, ctx.props.meta, options,
                    (meta, width, height) => ui.spacer({ key: 'placeholder',
                      props: { dataWidth: width, dataHeight: height, metaWidth: meta && meta.intrinsicWidth },
                      style: { width, height } }));
                }
                """);
        return UiScriptTestModules.load(sources, entry);
    }

    private static Map<String, Object> metadata(String kind, String availability) {
        var metadata = new HashMap<String, Object>();
        metadata.put("kind", kind);
        metadata.put("id", "combatant:resolved");
        metadata.put("availability", availability);
        metadata.put("intrinsicWidth", 24);
        metadata.put("intrinsicHeight", 32);
        metadata.put("generation", 0);
        metadata.put("revision", 0);
        metadata.put("sampling", "default");
        metadata.put("colorEncoding", "unspecified");
        return metadata;
    }

    private static UiScriptRenderResult render(UiScriptEngine.Instance instance, UiScriptModule module,
                                                String kind, String availability, String mode) {
        return instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(Map.of("meta", metadata(kind, availability), "mode", mode))));
    }

    @Test void readySvgSpriteAndPlayerHeadLowerThroughActualJavetTransport() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var svg = render(instance, module, "svg", "ready", "tint");
            assertTrue(svg.success(), () -> String.valueOf(svg.error()));
            var image = svg.root();
            assertEquals(UiNodeType.IMAGE, image.type());
            assertEquals("art", image.key());
            assertEquals("provider", image.props().get("assetType"));
            assertEquals("combatant:request", image.props().get("asset"));
            assertEquals("#80123456", image.props().get("tint"));
            assertEquals(false, image.props().get("interactive"));
            assertEquals("none", image.props().get("pointerEvents"));
            assertNull(image.props().get("gradientEnabled"));

            var gradient = render(instance, module, "svg", "ready", "svg-gradient");
            assertTrue(gradient.success(), () -> String.valueOf(gradient.error()));
            assertEquals(true, gradient.root().props().get("gradientEnabled"));
            assertEquals("#00000000", gradient.root().props().get("gradientStartColor"));
            assertEquals("#FFFFFFFF", gradient.root().props().get("gradientEndColor"));
            assertEquals(45f, ((Number) gradient.root().props().get("gradientAngle")).floatValue());

            var sprite = render(instance, module, "gui-sprite", "ready", "default");
            assertTrue(sprite.success(), () -> String.valueOf(sprite.error()));
            assertEquals(UiNodeType.IMAGE, sprite.root().type());
            assertNull(sprite.root().props().get("tint"));
            assertNull(sprite.root().props().get("alphaMask"));

            var head = render(instance, module, "player-head", "ready", "head-layer");
            assertTrue(head.success(), () -> String.valueOf(head.error()));
            assertEquals(UiNodeType.IMAGE, head.root().type());
            assertEquals(false, head.root().props().get("secondLayer"));

            var pending = render(instance, module, "player-head", "pending", "head-layer");
            assertTrue(pending.success(), () -> String.valueOf(pending.error()));
            assertEquals(UiNodeType.SPACER, pending.root().type());
            assertEquals("placeholder", pending.root().key());
            assertEquals(24, ((Number) pending.root().props().get("dataWidth")).intValue());
            assertEquals(32, ((Number) pending.root().props().get("dataHeight")).intValue());
            assertEquals(24, ((Number) pending.root().props().get("metaWidth")).intValue());
            assertEquals(24f, ((Number) pending.root().inlineStyle().values().get("width")).floatValue());
            assertEquals(32f, ((Number) pending.root().inlineStyle().values().get("height")).floatValue());
        }
    }

    @Test void unsupportedBranchOptionsFailBeforePublishingAnImageNode() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var badAlpha = render(instance, module, "player-head", "ready", "bad-alpha");
            assertFalse(badAlpha.success());
            assertTrue(badAlpha.error().message().contains("alpha masking is unsupported"),
                    () -> badAlpha.error().message());
            var badLayer = render(instance, module, "gui-sprite", "ready", "bad-layer");
            assertFalse(badLayer.success());
            assertTrue(badLayer.error().message().contains("secondLayer is only supported for player-head"),
                    () -> badLayer.error().message());
        }
    }
}
