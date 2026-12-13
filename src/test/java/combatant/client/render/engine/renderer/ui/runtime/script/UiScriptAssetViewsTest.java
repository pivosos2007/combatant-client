/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetResolver;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleResolver;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptAssetViewsTest {
    private static final long REVISION = 9007199254740993L;
    private static final UiProps REQUEST = new UiProps(Map.of("assetType", "custom-media", "asset", "combatant:requested",
            "intrinsicWidth", 20, "intrinsicHeight", 30));

    private static UiAssetRef reference(UiAssetRef.Availability state) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "combatant:resolved", 24, 32, state, 0, REVISION,
                UiAssetRef.Sampling.LINEAR, UiAssetRef.ColorEncoding.SRGB);
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/asset-views.js");
        var library = UiScriptModuleId.of("combatant:api/assets.js");
        String code;
        try (var stream = Objects.requireNonNull(UiScriptAssetViewsTest.class.getResourceAsStream("/assets/combatant/ui/api/assets.js"))) {
            code = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(library, code, entry, """
                import { assets } from '../api/assets.js';
                import { ui } from '../api/ui.js';
                const request = assets.request('custom-media', 'combatant:requested', 20, 30);
                const Image = ui.component('Image', {}, props => assets.present(request, props.view, (req, meta) => {
                  if (meta.revision !== 9007199254740993n) throw new Error('inexact revision');
                  return ui.image(req);
                }));
                export function render(ctx) { return Image({key:'slot',view:ctx.props.view}); }
                """)), entry);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module, Map<String, Object> metadata) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.of("view", metadata)));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    @Test void ownerProjectionAndScriptPresentationRespectAvailabilityAndOriginalRequest() throws Exception {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var state = new AtomicReference<>(UiAssetRef.Availability.PENDING);
        var module = module();
        try (var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
             var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var registration = registry.registerScoped("custom-media", UiAssetKind.TEXTURE, owner,
                    (p,t,i,w,h) -> reference(state.get()));
            var pending = UiScriptAssetViews.snapshot(resolver, REQUEST);
            assertEquals(registration.generation(), pending.get("generation"));
            assertEquals(REVISION, pending.get("revision"));
            assertEquals("pending", pending.get("availability"));
            assertEquals("linear", pending.get("sampling"));
            assertEquals("srgb", pending.get("colorEncoding"));
            assertThrows(UnsupportedOperationException.class, () -> pending.put("id", "bad"));
            var placeholder = render(instance, module, pending);
            assertEquals(UiNodeType.SPACER, placeholder.type());
            assertEquals(24.0f, new UiStyleResolver(null).resolve(placeholder).width().floatValue());
            state.set(UiAssetRef.Availability.READY);
            var ready = UiScriptAssetViews.snapshot(resolver, REQUEST);
            assertEquals("combatant:resolved", ready.get("id"));
            var image = render(instance, module, ready);
            assertEquals(placeholder.key(), image.key());
            assertEquals(UiNodeType.IMAGE, image.type());
            assertEquals("combatant:requested", image.props().string("asset", ""));
            assertEquals("combatant:resolved", resolver.resolve(image.props()).id());
            owner.close();
            assertNull(resolver.resolve(image.props()));
            var absent = UiScriptAssetViews.snapshot(resolver, REQUEST);
            assertEquals("absent", absent.get("availability"));
            assertEquals(registration.generation(), absent.get("generation"));
            assertEquals(0L, absent.get("revision"));
            assertEquals("pending", pending.get("availability"));
            assertEquals("ready", ready.get("availability"));
            assertEquals(UiNodeType.SPACER, render(instance, module, absent).type());
            assertEquals(UiNodeType.SPACER, render(instance, module, null).type());
            try (var replacement = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                registry.registerScoped("custom-media", UiAssetKind.TEXTURE, replacement, (p,t,i,w,h) -> reference(UiAssetRef.Availability.READY));
                var next = UiScriptAssetViews.snapshot(resolver, REQUEST);
                assertTrue((Long) next.get("generation") > (Long) ready.get("generation"));
                assertEquals(REVISION, next.get("revision"));
            }
        }
    }

    @Test void fractionalNativeDimensionsAndNonblankIdsSurviveDetachedPresentation() throws Exception {
        var reference = new UiAssetRef(UiAssetKind.TEXTURE, "\u00a0", 0.1f, 1.25f,
                UiAssetRef.Availability.PENDING, 1, REVISION,
                UiAssetRef.Sampling.LINEAR, UiAssetRef.ColorEncoding.SRGB);
        var metadata = UiScriptAssetViews.snapshot(reference);
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var placeholder = render(instance, module, metadata);
            assertEquals(UiNodeType.SPACER, placeholder.type());
            var style = new UiStyleResolver(null).resolve(placeholder);
            assertEquals(0.1f, style.width().floatValue());
            assertEquals(1.25f, style.height().floatValue());
        }
        assertEquals("\u00a0", metadata.get("id"));
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptAssetViews.snapshot(UiAssetRef.texture("\034 ", 16, 16)));
    }

    @Test void projectionRejectsMalformedLegacyMetadataAndKeepsMissingDistinct() {
        assertNull(UiScriptAssetViews.snapshot(new UiAssetResolver(), UiProps.EMPTY));
        assertThrows(IllegalArgumentException.class, () -> UiScriptAssetViews.snapshot(UiAssetRef.texture("", 16, 16)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptAssetViews.snapshot(UiAssetRef.texture("id", Float.NaN, 16)));
        assertEquals("player-head", UiScriptAssetViews.snapshot(new UiAssetRef(UiAssetKind.PLAYER_HEAD, "id", 0, 0)).get("kind"));
    }
}
