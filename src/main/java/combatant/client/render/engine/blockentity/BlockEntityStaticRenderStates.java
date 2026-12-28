/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.blockentity;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.CopperGolemStatueBlockRenderer;
import net.minecraft.client.renderer.blockentity.LecternRenderer;
import net.minecraft.client.renderer.blockentity.TheEndPortalRenderer;

/**
 * Classification of vanilla block-entity renderers whose extracted render state contains only
 * block-state-derived fields plus the base fields refreshed on reuse. Any renderer that reads
 * block-entity counters, items, animation progress, skins or world neighbors stays on immediate
 * extraction. Exact class checks keep wrappers/subclasses on the safe path.
 */
public final class BlockEntityStaticRenderStates {
    private BlockEntityStaticRenderStates() {
    }

    public static boolean isStaticRenderer(BlockEntityRenderer<?, ?> renderer) {
        return renderer != null && isStaticRendererType(renderer.getClass());
    }

    public static boolean isStaticRendererType(Class<?> rendererType) {
        return rendererType == LecternRenderer.class
                || rendererType == CopperGolemStatueBlockRenderer.class
                || rendererType == TheEndPortalRenderer.class;
    }
}
