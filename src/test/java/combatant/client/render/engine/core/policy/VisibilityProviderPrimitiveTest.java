/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core.policy;

import combatant.client.render.sodium.SodiumWorldVisibilityView;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class VisibilityProviderPrimitiveTest {
    @Test
    void defaultPrimitiveOverloadPreservesBoxAndWorldOverlayQueryContract() {
        CapturingProvider provider = new CapturingProvider();
        assertFalse(provider.isBoxVisible(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, null));

        assertNotNull(provider.lastQuery);
        assertEquals(provider.lastBox, provider.lastQuery.box());
        assertTrue(provider.lastQuery.useSectionVisibility());
        assertFalse(provider.lastQuery.alwaysVisible());
        assertEquals("world_overlay", provider.lastQuery.reason());

        VisibilityQuery explicit = VisibilityQuery.alwaysVisible(new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0), "hud");
        assertFalse(provider.isBoxVisible(-1.0, -2.0, -3.0, 4.0, 5.0, 6.0, explicit));
        assertSame(explicit, provider.lastQuery);
        assertEquals(-1.0, provider.lastBox.minX);
        assertEquals(6.0, provider.lastBox.maxZ);
    }

    @Test
    void providerPrimitiveOverrideAndAlwaysVisibleBypassAabbConstruction() {
        PrimitiveProvider provider = new PrimitiveProvider();
        assertFalse(provider.isBoxVisible(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, null));
        assertFalse(provider.aabbCalled);
        assertEquals(1.0, provider.lastMinX);
        assertEquals(6.0, provider.lastMaxZ);

        assertTrue(VisibilityProvider.ALWAYS_VISIBLE.isBoxVisible(-1.0e9, -1.0e9, -1.0e9,
                1.0e9, 1.0e9, 1.0e9, null));
        assertTrue(VisibilityProvider.ALWAYS_VISIBLE.isBoxVisible(new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0),
                VisibilityQuery.alwaysVisible(new AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0), "hud")));
    }

    @Test
    void sodiumPrimitiveViewContractFallsBackToAabbForOtherImplementations() {
        AABB[] captured = new AABB[1];
        SodiumWorldVisibilityView view = box -> {
            captured[0] = box;
            return false;
        };
        assertFalse(view.combatant$isBoxVisible(1.0, 2.0, 3.0, 4.0, 5.0, 6.0));
        assertNotNull(captured[0]);
        assertEquals(1.0, captured[0].minX);
        assertEquals(6.0, captured[0].maxZ);
    }

    private static class CapturingProvider implements VisibilityProvider {
        private boolean result = false;
        private AABB lastBox;
        private VisibilityQuery lastQuery;

        @Override
        public boolean isBoxVisible(AABB box) {
            lastBox = box;
            return result;
        }

        @Override
        public boolean isBoxVisible(AABB box, VisibilityQuery query) {
            lastBox = box;
            lastQuery = query;
            return result;
        }
    }

    private static final class PrimitiveProvider implements VisibilityProvider {
        private boolean aabbCalled;
        private double lastMaxZ;
        private double lastMinX;

        @Override
        public boolean isBoxVisible(AABB box) {
            aabbCalled = true;
            return true;
        }

        @Override
        public boolean isBoxVisible(double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ,
                                    VisibilityQuery query) {
            lastMinX = minX;
            lastMaxZ = maxZ;
            return false;
        }
    }
}
