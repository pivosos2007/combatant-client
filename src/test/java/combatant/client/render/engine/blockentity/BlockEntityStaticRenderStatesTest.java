/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.CopperGolemStatueBlockRenderer;
import net.minecraft.client.renderer.blockentity.LecternRenderer;
import net.minecraft.client.renderer.blockentity.TheEndGatewayRenderer;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlockEntityStaticRenderStatesTest {
    @Test
    void onlyBlockStateDerivedRenderersAreEligible() {
        assertTrue(BlockEntityStaticRenderStates.isStaticRendererType(LecternRenderer.class));
        assertTrue(BlockEntityStaticRenderStates.isStaticRendererType(CopperGolemStatueBlockRenderer.class));
        assertTrue(BlockEntityStaticRenderStates.isStaticRendererType(TheEndPortalRenderer.class));

        assertFalse(BlockEntityStaticRenderStates.isStaticRendererType(ChestRenderer.class));
        assertFalse(BlockEntityStaticRenderStates.isStaticRendererType(TheEndGatewayRenderer.class));
        assertFalse(BlockEntityStaticRenderStates.isStaticRendererType(null));
        assertFalse(BlockEntityStaticRenderStates.isStaticRenderer(null));
    }
}
