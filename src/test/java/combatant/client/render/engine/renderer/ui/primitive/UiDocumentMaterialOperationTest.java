/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.runtime.OwnerScope;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiDocumentMaterialOperationTest {
    private static final String TYPE = "material-pattern";
    private static final String ASSET = "original-pattern";

    private static final class Access implements UiAssetTextureAccess {
        UiAssetRegistry registry = new UiAssetRegistry();

        @Override public UiAssetRegistry registry() { return registry; }

        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Encoding must not acquire a GPU lease");
        }
    }

    private static OwnerScope owner() {
        return new OwnerScope(UiDocumentMaterialOperationTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
    }

    private static UiAssetRef reference(UiAssetRef.Availability availability, long revision) {
        return new UiAssetRef(UiAssetKind.TEXTURE, "resolved-pattern", 16, 16, availability,
                0L, revision, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);
    }

    private static UiDrawOperation operation(Access access) {
        var input = UiMaterialTextureInput.deferred(Map.of("assetType", TYPE, "asset", ASSET));
        var instance = UiShaderMaterialSpec.definition(Identifier.parse("test:document_material"),
                Identifier.parse("combatant:shaders/ui/materials/custom/texture_tint.glsl"),
                List.of(), List.of(new UiShaderMaterialSpec.Texture("pattern", input))).instantiate(Map.of());
        return UiMaterialComponent.material(UiShape.roundedRect(0, 0, 16, 16, 2), UiPaint.solid(-1), instance, access);
    }

    @Test void foreignDocumentIsRejectedBeforeItsProviderIsInvoked() {
        var access = new Access();
        var original = access.registry;
        var foreign = new UiAssetRegistry();
        var foreignReads = new AtomicInteger();
        try (var scope = owner()) {
            foreign.registerScoped(TYPE, UiAssetKind.TEXTURE, scope, (p, t, i, w, h) -> {
                foreignReads.incrementAndGet();
                return reference(UiAssetRef.Availability.READY, 1);
            });
            var draw = operation(access);
            access.registry = foreign;
            // A rejected operation must not dereference a draw context or reach the encoder.
            assertDoesNotThrow(() -> draw.encode(null));
            assertEquals(0, foreignReads.get());
            assertNotSame(original, access.registry());
        }
    }

    @Test void documentChangeDuringMetadataResolutionRejectsTheDraw() {
        var access = new Access();
        var original = access.registry;
        var foreign = new UiAssetRegistry();
        var originalReads = new AtomicInteger();
        var foreignReads = new AtomicInteger();
        try (var first = owner(); var second = owner()) {
            original.registerScoped(TYPE, UiAssetKind.TEXTURE, first, (p, t, i, w, h) -> {
                assertEquals(ASSET, i);
                originalReads.incrementAndGet();
                access.registry = foreign;
                return reference(UiAssetRef.Availability.READY, 1);
            });
            foreign.registerScoped(TYPE, UiAssetKind.TEXTURE, second, (p, t, i, w, h) -> {
                foreignReads.incrementAndGet();
                return reference(UiAssetRef.Availability.READY, 1);
            });
            var draw = operation(access);
            assertDoesNotThrow(() -> draw.encode(null));
            assertDoesNotThrow(() -> draw.encode(null));
            assertEquals(1, originalReads.get());
            assertEquals(0, foreignReads.get());
        }
    }

    @Test void unchangedDocumentResolvesDeferredRequestsOnEachEncoding() {
        var access = new Access();
        var reads = new AtomicInteger();
        try (var scope = owner()) {
            access.registry.registerScoped(TYPE, UiAssetKind.TEXTURE, scope, (p, t, i, w, h) -> {
                assertEquals(ASSET, i);
                return reference(UiAssetRef.Availability.PENDING, reads.incrementAndGet());
            });
            var draw = operation(access);
            assertEquals(0, reads.get());
            // Pending content is still retried on later encodings, without a GPU lease.
            assertDoesNotThrow(() -> draw.encode(null));
            assertDoesNotThrow(() -> draw.encode(null));
            assertEquals(2, reads.get());
        }
    }
}
