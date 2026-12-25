/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.render.ShaderEspRenderContext;
import combatant.client.render.engine.entity.ItemFrameItemCulling;
import combatant.client.render.engine.entity.MapFaceCulling;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemFrameRenderer;
import net.minecraft.client.renderer.entity.state.ItemFrameRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.ItemFrame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ItemFrameRenderer.class, priority = 1200)
public abstract class ItemFrameRendererMixin {
    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void combatant$noRenderItemFrame(
            ItemFrameRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.offEntity(NoRender.OPTION_ITEM_FRAMES)) {
            ci.cancel();
        }
    }

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;" +
                    "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;" +
                    "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MapRenderer;submit(" +
                            "Lnet/minecraft/client/renderer/state/MapRenderState;" +
                            "Lcom/mojang/blaze3d/vertex/PoseStack;" +
                            "Lnet/minecraft/client/renderer/SubmitNodeCollector;ZI)V"
            )
    )
    private void combatant$cullBackFacingMap(MapRenderer instance, MapRenderState mapState,
                                             PoseStack poseStack, SubmitNodeCollector collector,
                                             boolean decorations, int lightCoords,
                                             Operation<Void> original,
                                             @Local(argsOnly = true) ItemFrameRenderState state,
                                             @Local(argsOnly = true) CameraRenderState camera) {
        if (!ShaderEspRenderContext.isActive() && state != null && camera != null
                && MapFaceCulling.shouldCull(state.direction, state.x, state.y, state.z, camera.pos)) {
            return;
        }
        original.call(instance, mapState, poseStack, collector, decorations, lightCoords);
    }

    @WrapOperation(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemFrameRenderState;" +
                    "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;" +
                    "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;" +
                            "submit(Lcom/mojang/blaze3d/vertex/PoseStack;" +
                            "Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
            )
    )
    private void combatant$cullItemFrameItemFaces(ItemStackRenderState instance, PoseStack poseStack,
                                                  SubmitNodeCollector collector, int lightCoords,
                                                  int overlayCoords, int outlineColor,
                                                  Operation<Void> original,
                                                  @Local(argsOnly = true) ItemFrameRenderState state,
                                                  @Local(argsOnly = true) CameraRenderState camera) {
        if (ShaderEspRenderContext.isActive() || state == null || camera == null
                || state.direction == null || camera.pos == null) {
            original.call(instance, poseStack, collector, lightCoords, overlayCoords, outlineColor);
            return;
        }
        boolean backOccluded = false;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft != null && minecraft.level != null) {
            BlockPos behind = BlockPos.containing(state.x, state.y, state.z)
                    .relative(state.direction.getOpposite());
            backOccluded = ItemFrameItemCulling.isBackOccluded(
                    minecraft.level.getBlockState(behind), state.direction);
        }
        var context = new ItemFrameItemCulling.Context(
                state.isInvisible, backOccluded, camera.pos, state.x, state.y, state.z);
        try (var ignored = ItemFrameItemCulling.enter(context)) {
            original.call(instance, poseStack, collector, lightCoords, overlayCoords, outlineColor);
        }
    }

    @Inject(
            method = "shouldShowName(Lnet/minecraft/world/entity/decoration/ItemFrame;D)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void combatant$noRenderItemFrameName(ItemFrame frame, double distanceSq, CallbackInfoReturnable<Boolean> cir) {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender != null && noRender.offEntity(NoRender.OPTION_ITEM_FRAME_NAME_TAGS)) {
            cir.setReturnValue(false);
        }
    }
}
