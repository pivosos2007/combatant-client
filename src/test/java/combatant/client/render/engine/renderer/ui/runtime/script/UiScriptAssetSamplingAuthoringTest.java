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
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptAssetSamplingAuthoringTest {
    private static final UiProps REQUEST = new UiProps(Map.of("assetType", "custom-media",
            "asset", "combatant:requested", "intrinsicWidth", 20, "intrinsicHeight", 30));

    private static String api(String name) throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptAssetSamplingAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/" + name))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/asset-sampling-authoring.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                UiScriptModuleId.of("combatant:api/assets.js"), api("assets.js"),
                UiScriptModuleId.of("combatant:api/asset-image.js"), api("asset-image.js"),
                UiScriptModuleId.of("combatant:api/paint.js"), api("paint.js"),
                UiScriptModuleId.of("combatant:api/range.js"), api("range.js"), entry, """
                import {assets} from '../api/assets.js';
                import {assetImage} from '../api/asset-image.js';
                const request = assets.request('custom-media','combatant:requested',20,30);
                export function render(ctx) {
                  return assetImage.present(request,ctx.props.view,{
                    key:'art',sampling:ctx.props.sampling,alphaMask:true
                  });
                }
                """)), entry);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module,
                                     Map<String, Object> metadata, String sampling) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 100,
                UiProps.fromDetachedSnapshot(Map.of("view", metadata, "sampling", sampling))));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    private static UiAssetRef ready(UiAssetRef.Sampling sampling, long revision) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "combatant:resolved", 24, 32,
                UiAssetRef.Availability.READY, 0, revision, sampling, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    @Test void defaultDoesNotFreezeTheSamplingPolicyOfAnOlderOwnerProjection() throws Exception {
        var registry = new UiAssetRegistry();
        var resolver = new UiAssetResolver(registry);
        var current = new AtomicReference<>(ready(UiAssetRef.Sampling.LINEAR, 1));
        var module = module();
        try (var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
             var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var registration = registry.registerScoped("custom-media", UiAssetKind.TEXTURE, owner,
                    (p,t,i,w,h) -> current.get());
            var first = UiScriptAssetViews.snapshot(resolver, REQUEST);
            assertEquals(registration.generation(), first.get("generation"));
            assertEquals("linear", first.get("sampling"));
            var inherited = render(instance, module, first, "default");
            var constrained = render(instance, module, first, "linear");
            assertEquals(UiNodeType.IMAGE, inherited.type());
            assertNull(inherited.props().get("filterMode"));
            assertEquals("linear", constrained.props().get("filterMode"));
            assertEquals("combatant:requested", inherited.props().string("asset", ""));

            // The retained tree may still contain the older projection when the
            // provider publishes a replacement. Only the explicit constraint survives.
            current.set(ready(UiAssetRef.Sampling.NEAREST, 2));
            var next = resolver.resolve(inherited.props());
            assertEquals(UiAssetRef.Sampling.NEAREST, next.sampling());
            assertEquals(2L, next.revision());
            assertNull(inherited.props().get("filterMode"));
            assertEquals("linear", constrained.props().get("filterMode"));
            var updated = render(instance, module, UiScriptAssetViews.snapshot(resolver, REQUEST), "default");
            assertEquals(inherited.key(), updated.key());
            assertNull(updated.props().get("filterMode"));
            owner.close();
            assertNull(resolver.resolve(inherited.props()));
            assertEquals(UiNodeType.SPACER, render(instance, module,
                    UiScriptAssetViews.snapshot(resolver, REQUEST), "default").type());
        }
    }
}
