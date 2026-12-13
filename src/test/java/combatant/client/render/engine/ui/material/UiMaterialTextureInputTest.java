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
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialTextureInputTest {
    private static final class Access implements UiAssetTextureAccess {
        final UiAssetRegistry registry = new UiAssetRegistry();
        int acquired;
        public UiAssetRegistry registry() { return registry; }
        public Lease acquire(UiProps props, UiAssetRef expected, RenderResourceManager resources) {
            acquired++;
            throw new AssertionError("CPU material creation must not acquire GPU resources");
        }
    }

    private static UiAssetRef reference(long generation, long revision, UiAssetRef.Availability availability) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "resolved-id", 16, 16, availability, generation, revision,
                UiAssetRef.Sampling.NEAREST, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private static final Map<String, Object> REQUEST = Map.of("assetType", "test-provider", "asset", "original-id");

    @Test void requiresVersionedReadyReferenceAndDetachedOriginalRequest() {
        var access = new Access();
        var ref = reference(2, 1, UiAssetRef.Availability.READY);
        var props = new HashMap<>(REQUEST);
        var input = new UiMaterialTextureInput(access, ref, props);
        props.put("asset", "unrelated");
        assertSame(access.registry, input.registry());
        assertSame(ref, input.expected());
        assertEquals("original-id", input.request().get("asset"));
        assertEquals("test-provider", input.request().get("assetType"));
        assertThrows(UnsupportedOperationException.class, () -> input.request().values().put("asset", "mutated"));
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialTextureInput(access,
                reference(0, 1, UiAssetRef.Availability.READY), REQUEST));
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialTextureInput(access,
                reference(2, 1, UiAssetRef.Availability.PENDING), REQUEST));
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialTextureInput(access, ref,
                Map.of("assetType", "test", "asset", "id", "dynamic", new ArrayList<>())));
        assertThrows(IllegalArgumentException.class, () -> new UiMaterialTextureInput(access, ref, Map.of()));
        assertEquals(0, access.acquired);
    }

    @Test void mixedTextureAndSceneInputsDoNotAcquireDuringInstanceCreation() {
        var access = new Access();
        var input = new UiMaterialTextureInput(access, reference(2, 1, UiAssetRef.Availability.READY), REQUEST);
        var shader = Identifier.fromNamespaceAndPath("test", "shaders/material/mixed.glsl");
        var id = Identifier.fromNamespaceAndPath("test", "mixed");
        var def = UiShaderMaterialSpec.definition(id, shader,
                List.of(new UiShaderMaterialSpec.Toggle("enabled", true)),
                List.of(new UiShaderMaterialSpec.Texture("pattern", input)),
                new UiShaderMaterialSpec.Scene("backdrop", UiMaterialLightingSpec.Source.CAPTURED_SCENE));
        var instance = def.instantiate(Map.of("enabled", false));
        assertEquals(1, instance.value().wordCount());
        assertEquals(2, instance.value().sampledInputCount());
        assertEquals(UiMaterialLightingSpec.Source.CAPTURED_SCENE, instance.requiredInputs().lighting());
        assertTrue(instance.requiredInputs().materialTexture());
        assertSame(input, instance.value().textures().getFirst());
        assertEquals(0, access.acquired);
        assertThrows(IllegalArgumentException.class, () -> UiShaderMaterialSpec.definition(id, shader,
                List.of(), List.of(new UiShaderMaterialSpec.Texture("pattern", input)),
                new UiShaderMaterialSpec.Scene("pattern", UiMaterialLightingSpec.Source.CURRENT_TARGET)));
    }

    @Test void overridesKeepTextureIdentityOutOfNumericWordsAndPipelineKey() {
        var access = new Access();
        var first = new UiMaterialTextureInput(access, reference(2, 1, UiAssetRef.Availability.READY), REQUEST);
        var second = new UiMaterialTextureInput(access, reference(2, 2, UiAssetRef.Availability.READY), REQUEST);
        var shader = Identifier.fromNamespaceAndPath("combatant", "shaders/ui/materials/custom/texture_tint.glsl");
        var id = Identifier.fromNamespaceAndPath("test", "textured");
        var def = UiShaderMaterialSpec.definition(id, shader,
                List.of(new UiShaderMaterialSpec.Scalar("intensity", UiMaterialRegistry.Unit.FRACTION, 0f, 1f, .5f)),
                List.of(new UiShaderMaterialSpec.Texture("pattern", first)));
        var initial = def.instantiate(Map.of());
        var changed = initial.with(Map.of("pattern", second));
        assertTrue(initial.requiredInputs().materialTexture());
        assertSame(first, initial.value().textures().getFirst());
        assertSame(second, changed.value().textures().getFirst());
        assertEquals(1, changed.value().wordCount());
        assertEquals(initial.value().word(0), changed.value().word(0));
        assertSame(initial.value().fragmentVariant(2, false, 1), changed.value().fragmentVariant(2, false, 1));
        assertThrows(IllegalArgumentException.class, () -> changed.with(Map.of("pattern", "raw-id")));
        assertThrows(IllegalArgumentException.class, () -> UiShaderMaterialSpec.definition(id, shader,
                List.of(new UiShaderMaterialSpec.Toggle("pattern", true)), List.of(new UiShaderMaterialSpec.Texture("pattern", first))));
        assertEquals(0, access.acquired);
    }
}
