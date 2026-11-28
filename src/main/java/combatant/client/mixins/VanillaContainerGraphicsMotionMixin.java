/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import combatant.client.features.gui.inventory.VanillaContainerMotion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.model.object.banner.BannerFlagModel;
import net.minecraft.client.model.object.book.BookModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GuiGraphicsExtractor.class)
public abstract class VanillaContainerGraphicsMotionMixin {
    @WrapMethod(method = "containsPointInScissor(II)Z")
    private boolean combatant$containerScissorPoint(int x, int y, Operation<Boolean> original) {
        return original.call(x, y + VanillaContainerMotion.extractionOffset());
    }

    // Native picture-in-picture states store absolute bounds rather than the GUI pose.
    @WrapMethod(method = "entity(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FLorg/joml/Vector3fc;Lorg/joml/Quaternionfc;Lorg/joml/Quaternionfc;IIII)V")
    private void combatant$containerEntity(EntityRenderState state, float scale, Vector3fc translation,
                                            Quaternionfc rotation, Quaternionfc cameraRotation,
                                            int x0, int y0, int x1, int y1, Operation<Void> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        original.call(state, scale, translation, rotation, cameraRotation, x0, y0 + offset, x1, y1 + offset);
    }

    @WrapMethod(method = "book(Lnet/minecraft/client/model/object/book/BookModel;Lnet/minecraft/resources/Identifier;FFFIIII)V")
    private void combatant$containerBook(BookModel model, Identifier texture, float scale, float open,
                                          float page, int x0, int y0, int x1, int y1, Operation<Void> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        original.call(model, texture, scale, open, page, x0, y0 + offset, x1, y1 + offset);
    }

    @WrapMethod(method = "bannerPattern(Lnet/minecraft/client/model/object/banner/BannerFlagModel;Lnet/minecraft/world/item/DyeColor;Lnet/minecraft/world/level/block/entity/BannerPatternLayers;IIII)V")
    private void combatant$containerBanner(BannerFlagModel model, DyeColor color, BannerPatternLayers layers,
                                            int x0, int y0, int x1, int y1, Operation<Void> original) {
        int offset = VanillaContainerMotion.extractionOffset();
        original.call(model, color, layers, x0, y0 + offset, x1, y1 + offset);
    }

    @WrapMethod(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZZ)V")
    private void combatant$containerTooltipAnchor(net.minecraft.client.gui.Font font,
                                                  java.util.List<ClientTooltipComponent> components,
                                                  int x, int y, ClientTooltipPositioner positioner,
                                                  net.minecraft.resources.Identifier style,
                                                  boolean replaceExisting, boolean vanillaTooltipPositionFlag,
                                                  Operation<Void> original) {
        original.call(font, components, x, y + VanillaContainerMotion.extractionOffset(), positioner,
                style, replaceExisting, vanillaTooltipPositionFlag);
    }

}
