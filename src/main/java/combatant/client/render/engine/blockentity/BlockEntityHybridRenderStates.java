/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.blockentity.BellRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BrushableBlockRenderer;
import net.minecraft.client.renderer.blockentity.CampfireRenderer;
import net.minecraft.client.renderer.blockentity.ChestRenderer;
import net.minecraft.client.renderer.blockentity.ConduitRenderer;
import net.minecraft.client.renderer.blockentity.DecoratedPotRenderer;
import net.minecraft.client.renderer.blockentity.EnchantTableRenderer;
import net.minecraft.client.renderer.blockentity.HangingSignRenderer;
import net.minecraft.client.renderer.blockentity.ShulkerBoxRenderer;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.blockentity.StandingSignRenderer;

/**
 * Exact-class classification of dynamic renderers whose extract pass fully overwrites every
 * render-state field each frame. These receive a reused state shell and still run vanilla
 * extraction, avoiding per-frame state allocation without bypassing animation or block data.
 * Static-only renderers stay in {@link BlockEntityStaticRenderStates}; renderers that append
 * to existing state collections or return early while leaving incremental state behind remain
 * on fresh allocations. Exact class checks keep wrappers and subclasses on vanilla creation.
 */
public final class BlockEntityHybridRenderStates {
    private BlockEntityHybridRenderStates() {
    }

    public static boolean isReusableRenderer(BlockEntityRenderer<?, ?> renderer) {
        return renderer != null && isReusableRendererType(renderer.getClass());
    }

    public static boolean isReusableRendererType(Class<?> rendererType) {
        return rendererType == ChestRenderer.class
                || rendererType == ShulkerBoxRenderer.class
                || rendererType == BannerRenderer.class
                || rendererType == StandingSignRenderer.class
                || rendererType == HangingSignRenderer.class
                || rendererType == EnchantTableRenderer.class
                || rendererType == BellRenderer.class
                || rendererType == ConduitRenderer.class
                || rendererType == SkullBlockRenderer.class
                || rendererType == BeaconRenderer.class
                || rendererType == CampfireRenderer.class
                || rendererType == BrushableBlockRenderer.class
                || rendererType == DecoratedPotRenderer.class;
    }
}
