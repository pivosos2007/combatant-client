/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.blockentity.BellRenderer;
import net.minecraft.client.renderer.blockentity.BrushableBlockRenderer;
import net.minecraft.client.renderer.blockentity.CampfireRenderer;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.ConduitRenderer;
import net.minecraft.client.renderer.blockentity.DecoratedPotRenderer;
import net.minecraft.client.renderer.blockentity.EnchantTableRenderer;
import net.minecraft.client.renderer.blockentity.HangingSignRenderer;
import net.minecraft.client.renderer.blockentity.LecternRenderer;
import net.minecraft.client.renderer.blockentity.ShelfRenderer;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.blockentity.SpawnerRenderer;
import net.minecraft.client.renderer.blockentity.StandingSignRenderer;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;
import net.minecraft.client.renderer.blockentity.TrialSpawnerRenderer;
import net.minecraft.client.renderer.blockentity.VaultRenderer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlockEntityHybridRenderStatesTest {
    @Test
    void dynamicRenderersWithFullFieldOverwriteAreEligible() {
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(ChestRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(ShulkerBoxRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(BannerRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(StandingSignRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(HangingSignRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(EnchantTableRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(BellRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(ConduitRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(SkullBlockRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(BeaconRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(CampfireRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(BrushableBlockRenderer.class));
        assertTrue(BlockEntityHybridRenderStates.isReusableRendererType(DecoratedPotRenderer.class));
    }

    @Test
    void staticIncrementalAndUnknownRenderersStayOnTheirOwnPaths() {
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(LecternRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(TheEndPortalRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(ShelfRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(VaultRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(SpawnerRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(TrialSpawnerRenderer.class));
        assertFalse(BlockEntityHybridRenderStates.isReusableRendererType(null));
        assertFalse(BlockEntityHybridRenderStates.isReusableRenderer(null));
    }
}
