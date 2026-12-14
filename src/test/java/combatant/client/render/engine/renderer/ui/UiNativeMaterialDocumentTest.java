/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetKind;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRef;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.engine.ui.material.UiMaterialTextureInput;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class UiNativeMaterialDocumentTest {
    private static UiMaterialTextureInput input(Access access, String id) {
        var reference = new UiAssetRef(UiAssetKind.TEXTURE, id, 16, 16,
                UiAssetRef.Availability.READY, 1, 2, UiAssetRef.Sampling.DEFAULT,
                UiAssetRef.ColorEncoding.UNSPECIFIED);
        return new UiMaterialTextureInput(access, reference, Map.of("assetType", "test", "asset", id));
    }

    @Test
    void differentRequestsCanShareOneDocumentAccess() {
        var access = new Access(new UiAssetRegistry());
        assertTrue(UiNativeMaterialTextures.sameDocument(List.of()));
        assertTrue(UiNativeMaterialTextures.sameDocument(List.of(input(access, "test:first"), input(access, "test:second"))));
    }

    @Test
    void equalAssetVersionsDoNotAuthorizeMixedDocuments() {
        var first = input(new Access(new UiAssetRegistry()), "test:same");
        var second = input(new Access(new UiAssetRegistry()), "test:same");
        assertEquals(first.expected(), second.expected());
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(first, second)));
    }

    @Test
    void sameRegistryDoesNotAuthorizeIndependentAccesses() {
        var registry = new UiAssetRegistry();
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(
                input(new Access(registry), "test:first"), input(new Access(registry), "test:second"))));
    }

    @Test
    void replacedRegistryAndMixedGenerationsOfBindingAreRejected() {
        var access = new Access(new UiAssetRegistry());
        var previous = input(access, "test:first");
        access.registry = new UiAssetRegistry();
        var current = input(access, "test:second");
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(previous)));
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(current, previous)));
        assertTrue(UiNativeMaterialTextures.sameDocument(List.of(current)));
        access.registry = null;
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(current)));
    }

    @Test
    void unboundRequestsNeverPassPresentationPreflight() {
        var deferred = UiMaterialTextureInput.deferred(Map.of("assetType", "test", "asset", "test:deferred"));
        var bound = input(new Access(new UiAssetRegistry()), "test:bound");
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(deferred)));
        assertFalse(UiNativeMaterialTextures.sameDocument(List.of(bound, deferred)));
    }

    private static final class Access implements UiAssetTextureAccess {
        UiAssetRegistry registry;
        Access(UiAssetRegistry registry) { this.registry = registry; }
        @Override public UiAssetRegistry registry() { return registry; }
        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Document preflight must not acquire GPU resources");
        }
    }
}
