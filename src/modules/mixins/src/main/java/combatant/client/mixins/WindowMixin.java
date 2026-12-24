/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.platform.Window;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.WindowBranding;
import net.minecraft.server.packs.resources.IoSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.io.InputStream;
import java.util.List;

/** Window icon selection for Minecraft 26.3 platforms using standard PNG suppliers. */
@Mixin(Window.class)
public class WindowMixin {
    /**
     * Replaces the result of {@code IconSet.getStandardIcons} before the private
     * list overload decodes the images. Minecraft retains platform selection and SDL
     * surface ownership. The injection requires the supplier lookup to remain present.
     *
     * @param vanilla original release or snapshot suppliers
     * @return the complete selected set, preserving the original list on fallback
     */
    @ModifyExpressionValue(
            method = "setIcon(Lnet/minecraft/server/packs/PackMetadataResources;Lcom/mojang/blaze3d/platform/IconSet;)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/IconSet;getStandardIcons(Lnet/minecraft/server/packs/PackMetadataResources;)Ljava/util/List;"),
            require = 1)
    private List<IoSupplier<InputStream>> combatant$windowIcons(List<IoSupplier<InputStream>> vanilla) {
        return WindowBranding.icons(ClientRuntime.state(), vanilla);
    }
}
