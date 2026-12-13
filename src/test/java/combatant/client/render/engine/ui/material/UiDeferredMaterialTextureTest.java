/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.renderer.ui.draw.impl.UiShaderMaterialRecords;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiMaterialEncoder;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiDeferredMaterialTextureTest {
    private static final Map<String, Object> REQUEST = Map.of(
            "assetType", "material-pattern", "asset", "original-pattern", "intrinsicWidth", 32);
    private static final Identifier ID = Identifier.parse("test:material/shader/pattern");
    private static final Identifier SHADER = Identifier.parse("combatant:shaders/ui/materials/custom/texture_tint.glsl");

    private static final class Access implements UiAssetTextureAccess {
        UiAssetRegistry registry = new UiAssetRegistry();
        int acquired;
        public UiAssetRegistry registry() { return registry; }
        public Lease acquire(UiProps props, UiAssetRef expected, RenderResourceManager resources) {
            acquired++;
            throw new AssertionError("Metadata binding must never acquire a GPU lease");
        }
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiDeferredMaterialTextureTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiAssetRef ref(String id, long revision, UiAssetRef.Availability availability) {
        return new UiAssetRef(UiAssetKind.TEXTURE, id, 32, 32, availability, 0, revision,
                UiAssetRef.Sampling.LINEAR, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private static UiShaderMaterialSpec material(UiMaterialTextureInput input) {
        return UiShaderMaterialSpec.definition(ID, SHADER,
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, .5f)),
                List.of(new UiShaderMaterialSpec.Texture("pattern", input))).defaults();
    }

    @Test void documentNeutralDefaultsResolveAgainstEachDocumentWithoutRebindingBoundInputs() {
        var a = new Access();
        var b = new Access();
        var source = new HashMap<>(REQUEST);
        var input = UiMaterialTextureInput.deferred(source);
        source.put("asset", "mutated");
        var spec = material(input);
        assertFalse(spec.texturesBound());
        assertEquals("original-pattern", input.request().get("asset"));
        assertThrows(UnsupportedOperationException.class, () -> input.request().values().put("asset", "mutated"));
        assertThrows(IllegalStateException.class, input::expected);
        try (var oa = owner(); var ob = owner()) {
            a.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, oa, (p,t,i,w,h) -> {
                assertEquals("original-pattern", i);
                assertEquals(32f, w);
                return ref("first", 1, UiAssetRef.Availability.READY);
            });
            b.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, ob,
                    (p,t,i,w,h) -> ref("second", 1, UiAssetRef.Availability.READY));
            var first = spec.bindTextures(a);
            var second = spec.bindTextures(b);
            assertNotNull(first);
            assertNotNull(second);
            assertTrue(first.texturesBound());
            assertTrue(second.texturesBound());
            assertSame(a.registry, first.textures().getFirst().registry());
            assertSame(b.registry, second.textures().getFirst().registry());
            assertEquals("first", first.textures().getFirst().expected().id());
            assertEquals("second", second.textures().getFirst().expected().id());
            assertSame(first, first.bindTextures(a));
            assertNull(first.bindTextures(b));
            assertFalse(UiShaderMaterialSpec.sameBatchBinding(first, second));
            assertFalse(spec.texturesBound());
            assertSame(spec.parameterWords(), first.parameterWords());
            assertSame(spec.parameterWords(), second.parameterWords());
            assertSame(spec.fragmentVariant(2, false, 1), first.fragmentVariant(2, false, 1));
            assertSame(first.fragmentVariant(2, false, 1), second.fragmentVariant(2, false, 1));
            assertNull(UiMaterialEncoder.rejection(UiShape.roundedRect(0, 0, 20, 20, 3), UiPaint.solid(-1), first));
            assertNotNull(UiMaterialEncoder.rejection(UiShape.roundedRect(0, 0, 20, 20, 3), UiPaint.solid(-1), spec));
        }
        assertEquals(0, a.acquired + b.acquired);
    }

    @Test void sameRequestAndVersionCanMergeButRevisionAndProviderRetirementInvalidateNewBinding() {
        var access = new Access();
        var spec = material(UiMaterialTextureInput.deferred(REQUEST));
        var value = new AtomicReference<>(ref("resolved", 1, UiAssetRef.Availability.READY));
        long generation;
        try (var scope = owner()) {
            var registration = access.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, scope,
                    (p,t,i,w,h) -> value.get());
            generation = registration.generation();
            var first = spec.bindTextures(access);
            assertNotNull(first);
            assertTrue(UiShaderMaterialSpec.sameBatchBinding(first, spec.bindTextures(access)));
            value.set(ref("resolved", 2, UiAssetRef.Availability.READY));
            var revised = spec.bindTextures(access);
            assertNotNull(revised);
            assertFalse(UiShaderMaterialSpec.sameBatchBinding(first, revised));
            assertSame(first, first.bindTextures(access));
            assertEquals(1L, first.textures().getFirst().expected().revision());
            assertEquals(2L, revised.textures().getFirst().expected().revision());
            assertSame(first.parameterWords(), revised.parameterWords());
            var a = ByteBuffer.allocate(UiShaderMaterialRecords.byteSize(first)).order(ByteOrder.LITTLE_ENDIAN);
            var b = ByteBuffer.allocate(UiShaderMaterialRecords.byteSize(revised)).order(ByteOrder.LITTLE_ENDIAN);
            UiShaderMaterialRecords.write(first, a);
            UiShaderMaterialRecords.write(revised, b);
            assertArrayEquals(a.array(), b.array());
            for (var status : List.of(UiAssetRef.Availability.PENDING, UiAssetRef.Availability.ABSENT, UiAssetRef.Availability.FAILED)) {
                value.set(ref("resolved", 2, status));
                assertNull(spec.bindTextures(access));
            }
        }
        assertNull(spec.bindTextures(access));
        try (var scope = owner()) {
            access.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, scope,
                    (p,t,i,w,h) -> ref("resolved", 2, UiAssetRef.Availability.READY));
            var fresh = spec.bindTextures(access);
            assertNotNull(fresh);
            assertTrue(fresh.textures().getFirst().expected().generation() > generation);
        }
        assertEquals(0, access.acquired);
    }

    @Test void unavailableOrUnversionedInputsNeverUseLegacyFallbackOrPartiallyBind() {
        var access = new Access();
        var deferred = UiMaterialTextureInput.deferred(REQUEST);
        var missing = UiMaterialTextureInput.deferred(Map.of("assetType", "missing-provider", "asset", "unknown"));
        assertNull(deferred.bind(access));
        access.registry.register("material-pattern", (p,t,i,w,h) -> UiAssetRef.texture("legacy", 32, 32));
        assertNull(deferred.bind(access));
        access.registry.unregister("material-pattern");
        var spec = UiShaderMaterialSpec.definition(ID, SHADER, List.of(), List.of(
                new UiShaderMaterialSpec.Texture("first", deferred),
                new UiShaderMaterialSpec.Texture("second", missing))).defaults();
        try (var scope = owner()) {
            access.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, scope,
                    (p,t,i,w,h) -> ref("ready", 1, UiAssetRef.Availability.READY));
            assertNull(spec.bindTextures(access));
            assertFalse(spec.texturesBound());
            assertFalse(spec.textures().getFirst().isBound());
            assertFalse(spec.textures().getLast().isBound());
        }
        assertEquals(0, access.acquired);
    }

    @Test void changingOnlyTextureOverrideSharesNumericPayloadButNeverMergesDifferentRequests() {
        var deferred = UiMaterialTextureInput.deferred(REQUEST);
        var different = UiMaterialTextureInput.deferred(Map.of("assetType", "material-pattern", "asset", "different"));
        var def = UiShaderMaterialSpec.definition(ID, SHADER,
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0, 1, .5f)),
                List.of(new UiShaderMaterialSpec.Texture("pattern", deferred)));
        var original = def.instantiate(Map.of());
        var changed = original.with(Map.of("pattern", different));
        var numeric = changed.with(Map.of("intensity", .7f));
        assertSame(original.value().parameterWords(), changed.value().parameterWords());
        assertNotSame(changed.value().parameterWords(), numeric.value().parameterWords());
        var access = new Access();
        try (var scope = owner()) {
            access.registry.registerScoped("material-pattern", UiAssetKind.TEXTURE, scope,
                    (p,t,i,w,h) -> ref("same-resolved-id", 1, UiAssetRef.Availability.READY));
            assertFalse(UiShaderMaterialSpec.sameBatchBinding(original.value().bindTextures(access), changed.value().bindTextures(access)));
        }
        assertEquals(0, access.acquired);
        assertThrows(IllegalArgumentException.class, () -> UiMaterialTextureInput.deferred(Map.of("assetType", "texture", "asset", "id", "intrinsicWidth", -1)));
        assertThrows(IllegalArgumentException.class, () -> UiMaterialTextureInput.deferred(Map.of("assetType", "texture", "asset", "id", "mutable", new HashMap<>())));
    }
}
