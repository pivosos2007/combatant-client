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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialTextureRequestValidationTest {
    private final UiAssetRegistry registry = new UiAssetRegistry();
    private final UiAssetTextureAccess access = new UiAssetTextureAccess() {
        @Override public UiAssetRegistry registry() { return registry; }
        @Override public Lease acquire(UiProps request, UiAssetRef expected, RenderResourceManager resources) {
            throw new AssertionError("Request validation must not acquire a GPU lease");
        }
    };
    private static final UiAssetRef REF = new UiAssetRef(UiAssetKind.TEXTURE, "resolved", 16, 16,
            UiAssetRef.Availability.READY, 1, 2, UiAssetRef.Sampling.DEFAULT, UiAssetRef.ColorEncoding.UNSPECIFIED);

    @Test
    void boundAndDeferredRejectTheSameInvalidDimensions() {
        for (String name : List.of("intrinsicWidth", "intrinsicHeight")) {
            for (Object value : List.of(-1, -Double.MIN_VALUE, "16", true, Double.MAX_VALUE,
                    Double.NaN, Float.POSITIVE_INFINITY)) {
                Map<String, Object> request = Map.of("assetType", "test", "asset", "original", name, value);
                assertThrows(IllegalArgumentException.class, () -> UiMaterialTextureInput.deferred(request));
                assertThrows(IllegalArgumentException.class, () -> new UiMaterialTextureInput(access, REF, request));
            }
        }
    }

    @Test
    void omittedAndFiniteNonnegativeDimensionsRemainValid() {
        for (Map<String, Object> request : List.<Map<String, Object>>of(
                Map.of("assetType", "test", "asset", "original"),
                Map.of("assetType", "test", "asset", "original", "intrinsicWidth", 0, "intrinsicHeight", 16L),
                Map.of("assetType", "test", "asset", "original", "intrinsicWidth", 1.5d, "intrinsicHeight", 32f))) {
            var deferred = UiMaterialTextureInput.deferred(request);
            var bound = new UiMaterialTextureInput(access, REF, request);
            assertFalse(deferred.isBound());
            assertTrue(bound.isBound());
            assertEquals(request, deferred.request().values());
            assertEquals(request, bound.request().values());
            assertSame(REF, bound.expected());
        }
    }
}
