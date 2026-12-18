/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialTextureSetAdmissionTest {
    private static final Map<String, Object> REQUEST = Map.of("assetType", "pattern", "asset", "original");

    private static final class Access implements UiAssetTextureAccess {
        UiAssetRegistry registry = new UiAssetRegistry();
        @Override public UiAssetRegistry registry() { return registry; }
        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Metadata binding must not acquire GPU resources");
        }
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiMaterialTextureSetAdmissionTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiShaderMaterialSpec material(UiMaterialTextureInput first, UiMaterialTextureInput second) {
        return UiShaderMaterialSpec.definition(Identifier.parse("test:material/texture-set"),
                Identifier.parse("combatant:shaders/ui/materials/custom/texture_tint.glsl"), List.of(), List.of(
                        new UiShaderMaterialSpec.Texture("first", first),
                        new UiShaderMaterialSpec.Texture("second", second))).defaults();
    }

    @Test void foreignBoundSuffixRejectsBeforeResolvingDeferredPrefix() {
        var access = new Access();
        var foreign = new Access();
        var deferred = UiMaterialTextureInput.deferred(REQUEST);
        var calls = new AtomicInteger();
        try (var a = owner(); var b = owner()) {
            access.registry.registerScoped("pattern", UiAssetKind.TEXTURE, a, (p,t,i,w,h) -> {
                calls.incrementAndGet();
                return UiAssetRef.texture(i, w, h);
            });
            foreign.registry.registerScoped("pattern", UiAssetKind.TEXTURE, b,
                    (p,t,i,w,h) -> UiAssetRef.texture(i, w, h));
            var bound = deferred.bind(foreign);
            assertNotNull(bound);
            assertNull(material(deferred, bound).bindTextures(access));
            assertEquals(0, calls.get());
            // Registry identity alone does not grant another acquisition authority.
            foreign.registry = access.registry;
            var boundByOtherAccess = deferred.bind(foreign);
            assertNotNull(boundByOtherAccess);
            calls.set(0);
            assertNull(material(deferred, boundByOtherAccess).bindTextures(access));
            assertEquals(0, calls.get());
        }
    }

    @Test void documentChangeDuringProviderStopsRemainingRequestsAndAllowsRetry() {
        var access = new Access();
        var originalRegistry = access.registry;
        var replacement = new UiAssetRegistry();
        var calls = new AtomicInteger();
        var foreignCalls = new AtomicInteger();
        var first = UiMaterialTextureInput.deferred(REQUEST);
        var second = UiMaterialTextureInput.deferred(Map.of("assetType", "pattern", "asset", "second"));
        var spec = material(first, second);
        try (var a = owner(); var b = owner()) {
            originalRegistry.registerScoped("pattern", UiAssetKind.TEXTURE, a, (p,t,i,w,h) -> {
                if (calls.incrementAndGet() == 1) access.registry = replacement;
                return UiAssetRef.texture(i, w, h);
            });
            replacement.registerScoped("pattern", UiAssetKind.TEXTURE, b, (p,t,i,w,h) -> {
                foreignCalls.incrementAndGet();
                return UiAssetRef.texture(i, w, h);
            });
            assertNull(spec.bindTextures(access));
            assertEquals(1, calls.get());
            assertEquals(0, foreignCalls.get());
            assertFalse(spec.texturesBound());
            access.registry = originalRegistry;
            var resolved = spec.bindTextures(access);
            assertNotNull(resolved);
            assertTrue(resolved.texturesBound());
            assertSame(originalRegistry, resolved.textures().getFirst().registry());
            assertSame(originalRegistry, resolved.textures().getLast().registry());
            assertSame(spec.parameterWords(), resolved.parameterWords());
            assertSame(resolved, resolved.bindTextures(access));
            assertEquals(3, calls.get());
            assertEquals(0, foreignCalls.get());
        }
    }
}
