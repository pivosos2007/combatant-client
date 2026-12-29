/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.metadata;

import combatant.client.features.gui.hud.HudElementInfo;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudRenderSpace;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class HudElementMetadataResolverTest {
    @HudElementInfo(id = "probe", displayName = "Probe", description = "probe.description",
            enabledByDefault = true, order = 42)
    @HudPlacement(value = HudAnchor.BEFORE_CHAT, space = HudRenderSpace.SCALED)
    private static final class Annotated { }

    @HudElementRegister(order = 17)
    private static final class Registered { }

    private static final class Unannotated { }

    @HudPlacement(value = HudAnchor.BEFORE_HOTBAR, space = HudRenderSpace.UNSCALED)
    private static final class ExplicitPlacement { }

    @Test
    void resolvesElementInfoAndPlacementWithoutReflectionInElementModel() {
        HudElementMetadata metadata = HudElementMetadataResolver.require(Annotated.class);
        assertEquals("probe", metadata.id());
        assertEquals("Probe", metadata.title());
        assertEquals("probe.description", metadata.description());
        assertEquals(true, metadata.enabledByDefault());
        assertEquals(42, metadata.order());
        assertEquals(HudAnchor.BEFORE_CHAT, metadata.anchor());
        assertEquals(HudRenderSpace.SCALED, metadata.renderSpace());
        HudElementMetadata registered = HudElementMetadataResolver.resolveOrNull(Registered.class);
        assertNull(registered);
        assertEquals(17, HudElementMetadataResolver.orderOf(Registered.class));
        assertEquals(42, HudElementMetadataResolver.orderOf(Annotated.class));
        assertNull(HudElementMetadataResolver.orderOf(Unannotated.class));
        assertThrows(IllegalStateException.class,
                () -> HudElementMetadataResolver.require(Unannotated.class));
        HudPlacementMetadata explicit = HudElementMetadataResolver.resolvePlacement(ExplicitPlacement.class);
        assertEquals(HudAnchor.BEFORE_HOTBAR, explicit.anchor());
        assertEquals(HudRenderSpace.UNSCALED, explicit.renderSpace());
        assertEquals(HudAnchor.AFTER_SUBTITLES,
                HudElementMetadataResolver.resolvePlacement(Unannotated.class).anchor());
    }
}
